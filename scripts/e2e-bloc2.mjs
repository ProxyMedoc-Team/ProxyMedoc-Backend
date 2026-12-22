// Usage : node scripts/e2e-bloc2.mjs [http://localhost:18080]
// Backend lancé en mode développement (DEV_AUTH_ENABLED=true) avec ADMIN_EMAILS=admin.e2e@test.cm.
// Crée des comptes et des données de test : à lancer sur une base (ou un schéma) jetable, jamais en production.
// Bloc 2 (catalogue propre à chaque officine) : offres (STK-01), stock par mouvements (STK-02), alertes de seuil
// (STK-03), affichage public sans quantité (STK-04), désactivation (STK-05), recherche paginée et tris (REC-01/02),
// horaires et état ouvert/fermé (PHA-04), gardes validées par l'administration (PHA-03).
const B = process.argv[2] || 'http://localhost:18080';
const MDP = 'MotDePasse-e2e-123';
let ok = 0, ko = 0;

function verifier(cond, libelle, detail) {
  if (cond) { ok++; console.log('OK  ', libelle); }
  else { ko++; console.log('FAIL', libelle, detail === undefined ? '' : JSON.stringify(detail).slice(0, 500)); }
}

async function appel(methode, chemin, { jeton, json, form } = {}) {
  const h = {};
  if (jeton) h.Authorization = 'Bearer ' + jeton;
  let body;
  if (json !== undefined) { h['Content-Type'] = 'application/json'; body = JSON.stringify(json); }
  if (form) body = form;
  const r = await fetch(B + chemin, { method: methode, headers: h, body });
  const t = await r.text();
  let d; try { d = JSON.parse(t); } catch { d = t; }
  return { s: r.status, d };
}

const pdf = () => new Blob(['%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n'], { type: 'application/pdf' });
const run = Date.now().toString(36);
const q = encodeURIComponent;
/** Heure locale du Cameroun (UTC+1, sans heure d'été), format AAAA-MM-JJTHH:mm. */
const douala = (decalageMin = 0) => new Date(Date.now() + (60 + decalageMin) * 60e3).toISOString().slice(0, 16);
const aujourdhui = douala().slice(0, 10);
const QUANTITES = ['physique', 'bloque', 'disponible', 'stock', 'quantiteDisponible', 'quantiteBloquee'];
const sansQuantite = (o) => o && QUANTITES.every(k => !(k in o));

// ---------- Préparation : comptes et deux officines validées ----------
await appel('POST', '/api/auth/register', { json: { role: 'patient', nom: 'Admin', email: 'admin.e2e@test.cm', password: MDP } });
let r = await appel('POST', '/api/auth/register', { json: { role: 'patient', nom: 'Patient', prenom: 'E2E', email: `p.${run}@test.cm`, phone: '690000001', password: MDP } });
verifier(r.s === 200 && r.d.token, 'inscription patient', r);
const patient = r.d.token;
r = await appel('POST', '/api/auth/login', { json: { email: 'admin.e2e@test.cm', password: MDP } });
const admin = r.d.token;
verifier(!!admin, 'connexion admin', r);

async function officine(n, quartier, lat, lon) {
  const f = new FormData();
  Object.entries({ role: 'pharmacie', nom: 'Pharmacien' + n, prenom: 'E2E', email: `pharma${n}.${run}@test.cm`, phone: '69000009' + n, password: MDP,
    pharmacyName: `Pharmacie Bloc2-${n} ${run}`, pharmacyPhone: '69000008' + n, licence: 'LIC-B2-' + n, rue: 'Rue ' + n, quartier, ville: 'Yaoundé',
    latitude: String(lat), longitude: String(lon), horaires: '08h-20h' }).forEach(([k, v]) => f.append(k, v));
  f.append('agrementMinsante', pdf(), 'agrement.pdf');
  f.append('fichierRc', pdf(), 'rc.pdf');
  const x = await appel('POST', '/api/auth/register', { form: f });
  verifier(x.s === 200 && x.d.pharmacy?.id, 'inscription pharmacien ' + n, x);
  const v = await appel('PATCH', `/api/pharmacies/${x.d.pharmacy.id}/status`, { jeton: admin, json: { statut: 'VALIDEE' } });
  verifier(v.s === 200, 'officine ' + n + ' validée', v);
  return [x.d.token, x.d.pharmacy.id];
}
const [ph1, id1] = await officine(1, 'Bastos', 3.8930, 11.5130);
const [ph2, id2] = await officine(2, 'Mvog-Ada', 3.8610, 11.5300);

// ---------- 1. STK-01 : offres de l'officine ----------
const nomA = 'Zorbaxine' + run;
r = await appel('POST', '/api/officine/offres', { jeton: ph1, json: { denomination: nomA, dosage: '500 mg', formeGalenique: 'gélule', prix: 1500, quantiteInitiale: 10, seuilAlerte: 3 } });
verifier(r.s === 201 && r.d.physique === 10 && r.d.disponible === 10 && r.d.prix === 1500 && r.d.active && r.d.publiee,
  'création d\'une offre (stock initial 10, 1500 FCFA)', r);
const medA = r.d.id;
r = await appel('POST', '/api/officine/offres', { jeton: ph1, json: { denomination: nomA.toUpperCase(), dosage: '500 MG', formeGalenique: 'Gélule', prix: 1400 } });
verifier(r.s === 400, 'le même produit ne se crée pas deux fois dans une officine', r);
r = await appel('POST', '/api/officine/offres', { jeton: ph1, json: { denomination: 'X ' + run, prix: -5 } });
verifier(r.s === 400, 'prix négatif refusé', r);
r = await appel('POST', '/api/officine/offres', { jeton: patient, json: { denomination: 'X ' + run, prix: 5 } });
verifier(r.s === 403, 'un patient ne crée pas d\'offre', r);
r = await appel('PATCH', `/api/officine/offres/${medA}`, { jeton: ph2, json: { prix: 1 } });
verifier(r.s === 404, 'une autre officine ne modifie pas l\'offre (masquée, IDN-07)', r);
// Même dénomination chez l'officine 2, moins chère : chaque officine a son catalogue et ses prix.
r = await appel('POST', '/api/officine/offres', { jeton: ph2, json: { denomination: nomA, dosage: '500 mg', formeGalenique: 'gélule', prix: 1200, quantiteInitiale: 30 } });
verifier(r.s === 201 && r.d.id !== medA, 'même produit dans une autre officine, à son propre prix', r);
const medA2 = r.d.id;

// ---------- 2. STK-02 : stock par mouvements ----------
r = await appel('POST', `/api/officine/offres/${medA}/mouvements`, { jeton: ph1, json: { type: 'ENTREE', quantite: 5, motif: 'Livraison grossiste' } });
verifier(r.s === 201 && r.d.mouvement.physiqueAvant === 10 && r.d.mouvement.physiqueApres === 15 && r.d.offre.physique === 15,
  'entrée +5 : 10 → 15', r);
r = await appel('POST', `/api/officine/offres/${medA}/mouvements`, { jeton: ph1, json: { type: 'SORTIE', quantite: 20, motif: 'Casse' } });
verifier(r.s === 409, 'sortie au-delà du stock refusée (409)', r);
r = await appel('POST', `/api/officine/offres/${medA}/mouvements`, { jeton: ph1, json: { type: 'ENTREE', quantite: 5 } });
verifier(r.s === 400, 'mouvement sans motif refusé', r);
r = await appel('POST', `/api/officine/offres/${medA}/mouvements`, { jeton: ph1, json: { type: 'REPRISE', quantite: 5, motif: 'x' } });
verifier(r.s === 400, 'type REPRISE non saisissable', r);
r = await appel('POST', `/api/officine/offres/${medA}/mouvements`, { jeton: ph1, json: { type: 'INVENTAIRE', quantite: 4, motif: 'Comptage' } });
verifier(r.s === 201 && r.d.mouvement.quantite === -11 && r.d.offre.physique === 4 && r.d.alerte === null,
  'inventaire : physique = 4 (delta −11), toujours au-dessus du seuil 3', r);

// 10 sorties simultanées d'une boîte sur 4 : exactement 4 passent, le stock ne devient jamais négatif.
const sorties = await Promise.all(Array.from({ length: 10 }, (_, i) =>
  appel('POST', `/api/officine/offres/${medA}/mouvements`, { jeton: ph1, json: { type: 'SORTIE', quantite: 1, motif: 'Vente comptoir ' + i } })));
verifier(sorties.filter(x => x.s === 201).length === 4 && sorties.filter(x => x.s === 409).length === 6,
  'concurrence : 10 sorties sur 4 boîtes → 4 acceptées, 6 refusées', sorties.map(x => x.s));
const alertes = sorties.filter(x => x.s === 201).map(x => x.d.alerte).filter(Boolean).sort();
verifier(JSON.stringify(alertes) === JSON.stringify(['RUPTURE', 'STOCK_FAIBLE']), 'STK-03 : une alerte au seuil, une à la rupture', alertes);
r = await appel('GET', `/api/officine/offres/${medA}`, { jeton: ph1 });
verifier(r.s === 200 && r.d.physique === 0 && r.d.indicateur === 'RUPTURE', 'stock final 0 (RUPTURE)', r);

r = await appel('GET', `/api/officine/offres/${medA}/mouvements?page=0&taille=5`, { jeton: ph1 });
verifier(r.s === 200 && r.d.total === 7 && r.d.pages === 2 && r.d.contenu.length === 5 && r.d.contenu[0].physiqueApres === 0,
  'historique paginé : 7 mouvements (initial, entrée, inventaire, 4 sorties), plus récent d\'abord', r.d);
const somme = (await appel('GET', `/api/officine/offres/${medA}/mouvements?taille=100`, { jeton: ph1 })).d.contenu.reduce((s, m) => s + m.quantite, 0);
verifier(somme === 0, 'physique = somme des mouvements', somme);

// ---------- 3. STK-03 : notifications et liste des alertes ----------
r = await appel('GET', '/api/notifications/me', { jeton: ph1 });
const msgs = (r.d || []).map(n => n.message);
verifier(msgs.filter(m => m.startsWith('Stock bas : ' + nomA)).length === 1 && msgs.filter(m => m.startsWith('Rupture de stock : ' + nomA)).length === 1,
  'officine notifiée une fois au seuil, une fois à la rupture', msgs);
r = await appel('GET', '/api/officine/alertes', { jeton: ph1 });
verifier(r.s === 200 && r.d.some(o => o.id === medA), 'l\'offre en rupture figure dans les alertes', r);

// ---------- 4. STK-04 : affichage public ----------
r = await appel('POST', `/api/officine/offres/${medA}/mouvements`, { jeton: ph1, json: { type: 'ENTREE', quantite: 3, motif: 'Réassort' } });
r = await appel('GET', `/api/pharmacies/${id1}/offres`);
let pub = (r.d || []).find(o => o.id === medA);
verifier(r.s === 200 && pub?.indicateur === 'STOCK_FAIBLE' && pub.prix === 1500 && pub.dateMaj && sansQuantite(pub),
  'public : indicateur STOCK_FAIBLE, prix et date de mise à jour, aucune quantité', pub);
r = await appel('POST', `/api/officine/offres/${medA}/mouvements`, { jeton: ph1, json: { type: 'ENTREE', quantite: 20, motif: 'Réassort' } });
pub = (await appel('GET', `/api/pharmacies/${id1}/offres`)).d.find(o => o.id === medA);
verifier(pub?.indicateur === 'DISPONIBLE' && pub.reservable === true, 'public : DISPONIBLE (23 boîtes, seuil 3)', pub);

// ---------- 5. Visibilité, délivrabilité, désactivation (STK-05) ----------
const nomB = 'Quelvane' + run;
r = await appel('POST', '/api/officine/offres', { jeton: ph1, json: { denomination: nomB, dosage: '500 mg', prix: 300, quantiteInitiale: 2 } });
const medB = r.d.id;
pub = (await appel('GET', `/api/pharmacies/${id1}/offres`)).d.find(o => o.id === medB);
verifier(pub?.indicateur === 'STOCK_FAIBLE', 'sans seuil, 2 boîtes = STOCK_FAIBLE', pub);

r = await appel('PATCH', `/api/officine/offres/${medB}`, { jeton: ph1, json: { publiee: false } });
verifier(r.s === 200 && r.d.publiee === false && r.d.physique === 2, 'offre dépubliée (stock inchangé)', r);
r = await appel('GET', `/api/pharmacies/${id1}/offres`);
verifier(!r.d.some(o => o.id === medB), 'offre non publiée absente de la fiche publique', r.d.map(o => o.id));
r = await appel('GET', `/api/pharmacies/${id1}/details`);
verifier(!r.d.meds.some(m => m.id === medB), 'offre non publiée absente de /details (ancienne route)', r.d.meds.map(m => m.id));
verifier(r.d.meds.length > 0 && r.d.meds.every(m => !('stock' in m) && !('disponible' in m) && !('bloque' in m) && m.indicateur),
  'STK-04 : /details ne donne aucune quantité, seulement l\'indicateur', r.d.meds);
r = await appel('GET', '/api/pharmacies/with-stocks');
verifier(r.s === 200 && r.d.some(p => p.meds?.length) && r.d.every(p => (p.meds ?? []).every(m => !('stock' in m) && !('disponible' in m) && m.indicateur)),
  'STK-04 : /with-stocks ne donne aucune quantité', r.d.flatMap(p => p.meds ?? []).slice(0, 3));
r = await appel('POST', '/api/reservations', { jeton: patient, json: { medicamentId: medB, pharmacieId: id1, quantite: 1 } });
verifier(r.s === 400, 'offre non publiée : réservation refusée', r);
r = await appel('PATCH', `/api/officine/offres/${medB}`, { jeton: ph1, json: { publiee: true, delivrable: false } });
pub = (await appel('GET', `/api/pharmacies/${id1}/offres`)).d.find(o => o.id === medB);
verifier(pub?.indicateur === 'NON_DELIVRABLE' && pub.reservable === false, 'offre non délivrable : visible mais NON_DELIVRABLE', pub);
r = await appel('PATCH', `/api/officine/offres/${medB}`, { jeton: ph1, json: { delivrable: true } });

r = await appel('POST', `/api/officine/offres/${medA}/desactiver`, { jeton: ph1 });
verifier(r.s === 200 && r.d.active === false, 'offre désactivée', r);
r = await appel('GET', `/api/pharmacies/${id1}/offres`);
verifier(!r.d.some(o => o.id === medA), 'offre désactivée absente du public', r.d.map(o => o.id));
r = await appel('GET', '/api/officine/offres?etat=inactives', { jeton: ph1 });
verifier(r.s === 200 && r.d.contenu.some(o => o.id === medA) && r.d.total === 1, 'l\'officine retrouve son offre dans les inactives', r.d);
r = await appel('POST', `/api/officine/offres/${medA}/reactiver`, { jeton: ph1 });
verifier(r.s === 200 && r.d.active === true && r.d.physique === 23, 'offre réactivée avec son stock', r);
r = await appel('DELETE', `/api/medicaments/${medB}/stock`, { jeton: ph1 });
verifier(r.s === 204, 'ancienne route DELETE /stock : 204', r);
r = await appel('GET', `/api/officine/offres/${medB}`, { jeton: ph1 });
verifier(r.s === 200 && r.d.active === false, '… elle désactive l\'offre au lieu de la supprimer', r);
await appel('POST', `/api/officine/offres/${medB}/reactiver`, { jeton: ph1 });

// ---------- 6. Anciennes routes du frontend ----------
r = await appel('PUT', `/api/medicaments/${medB}/stock`, { jeton: ph1, json: { quantiteDisponible: 12, prixUnitaire: 299.6, seuilAlerte: 4 } });
verifier(r.s === 400, 'PUT /stock : prix décimal refusé (XAF entiers)', r);
r = await appel('PUT', `/api/medicaments/${medB}/stock`, { jeton: ph1, json: { quantiteDisponible: 12, prixUnitaire: 300, seuilAlerte: 4 } });
verifier(r.s === 200 && r.d.stock === 12 && r.d.prix === 300, 'PUT /stock (ancienne route) : 12 boîtes, prix 300', r);
r = await appel('GET', `/api/officine/offres/${medB}/mouvements`, { jeton: ph1 });
verifier(r.d.contenu[0]?.type === 'INVENTAIRE' && r.d.contenu[0].physiqueApres === 12, '… enregistré comme un INVENTAIRE', r.d.contenu[0]);
r = await appel('GET', '/api/pharmacies/me', { jeton: ph1 });
const vueB = r.d.meds?.find(m => m.id === medB);
verifier(vueB?.stock === 12 && vueB.disponible === 12 && vueB.seuilAlerte === 4, '/me : l\'officine voit ses quantités exactes', vueB);
r = await appel('POST', '/api/reservations', { jeton: patient, json: { medicamentId: medB, pharmacieId: id1, quantite: 13 } });
verifier(r.s === 400, 'réservation (ancienne route) au-delà du disponible refusée', r);
r = await appel('POST', '/api/reservations', { jeton: patient, json: { medicamentId: medB, pharmacieId: id1, quantite: 2 } });
verifier(r.s === 200, 'réservation (ancienne route) dans le disponible acceptée', r);

// ---------- 7. REC-01 / REC-02 : recherche paginée ----------
const pos = 'lat=3.8940&lon=11.5120';
r = await appel('GET', `/api/recherche?q=${q(nomA)}&${pos}&tri=distance`);
verifier(r.s === 200 && r.d.total === 2 && r.d.contenu.map(e => e.pharmacieId).join() === `${id1},${id2}`,
  'tri distance : officine 1 (proche) puis 2', r.d);
const e1 = r.d.contenu[0];
verifier(sansQuantite(e1) && e1.indicateur && ['route', 'vol_oiseau'].includes(e1.distanceType) && e1.distanceKm >= 0 && e1.etat,
  'résultat : indicateur, distance typée, état, aucune quantité', e1);
r = await appel('GET', `/api/recherche?q=${q(nomA)}&${pos}&tri=prix`);
verifier(r.d.contenu.map(e => e.prix).join() === '1200,1500', 'tri prix : le moins cher d\'abord', r.d.contenu.map(e => e.prix));
r = await appel('GET', `/api/recherche?q=${q(nomA)}&${pos}&tri=distance&rayon=2`);
verifier(r.d.total === 1 && r.d.contenu[0].pharmacieId === id1, 'rayon 2 km : seule l\'officine proche', r.d);
r = await appel('GET', `/api/recherche?q=${q(nomA)}&quartier=${q('mvog ada')}`);
verifier(r.d.total === 1 && r.d.contenu[0].pharmacieId === id2, 'filtre quartier « mvog ada » = Mvog-Ada', r.d);
r = await appel('GET', `/api/recherche?q=${q(nomA)}&${pos}&page=1&taille=1`);
verifier(r.s === 200 && r.d.page === 1 && r.d.taille === 1 && r.d.pages === 2 && r.d.contenu.length === 1, 'pagination', r.d);
r = await appel('GET', `/api/recherche?q=${q(nomA)}&tri=distance`);
verifier(r.s === 400, 'tri distance sans position → 400', r);

// ---------- REC-04 : itinéraire (OpenRouteService, ou ligne droite si indisponible) ----------
r = await appel('GET', `/api/pharmacies/${id1}/itineraire?${pos}`);
const itin = r.d;
const viaOrs = itin?.source === 'ors' && itin.distanceKm >= 0 && itin.durationMin >= 0 && itin.geometry?.length >= 2;
const repli = itin?.source === 'fallback' && itin.distanceKm === null && itin.geometry?.length === 2;
verifier(r.s === 200 && (viaOrs || repli), `itinéraire public vers l'officine (source : ${itin?.source})`, itin);
if (repli) console.log('   ⚠ ORS_API_KEY absente ou service indisponible : itinéraire en ligne droite');
r = await appel('GET', `/api/pharmacies/${id1}/itineraire?lat=48.85&lon=2.35`);
verifier(r.s === 400, 'itinéraire depuis une position hors du Cameroun → 400', r);
r = await appel('GET', '/api/pharmacies/999999/itineraire?' + pos);
verifier(r.s === 404, 'itinéraire vers une officine inconnue → 404', r);
r = await appel('GET', '/api/recherche?q=a');
verifier(r.s === 400, 'texte trop court → 400', r);
await appel('PATCH', `/api/officine/offres/${medA2}`, { jeton: ph2, json: { publiee: false } });
r = await appel('GET', `/api/recherche?q=${q(nomA)}`);
verifier(r.d.total === 1, 'offre non publiée absente de la recherche', r.d);
r = await appel('GET', `/api/pharmacies/search?q=${q(nomA)}`);
verifier(r.s === 200 && r.d.length === 1 && !('stock' in r.d[0].med) && r.d[0].med.indicateur && r.d[0].etat,
  'ancienne recherche : même filtre, sans quantité (STK-04), indicateur et état', r.d);
await appel('PATCH', `/api/officine/offres/${medA2}`, { jeton: ph2, json: { publiee: true } });

// ---------- 8. PHA-04 : horaires et état ----------
r = await appel('GET', `/api/pharmacies/${id2}`);
verifier(r.s === 200 && r.d.etat === 'INCONNU', 'sans horaires : INCONNU', r.d);
const semaine = [1, 2, 3, 4, 5, 6, 7].map(jour => ({ jour, ouverture: '00:00', fermeture: '23:59' }));
r = await appel('PUT', '/api/officine/horaires', { jeton: ph1, json: { plages: semaine } });
verifier(r.s === 200 && r.d.semaine.length === 7 && r.d.etat === 'OUVERTE', 'semaine 24h/24 : OUVERTE', r.d);
r = await appel('PUT', '/api/officine/horaires', { jeton: ph1, json: { plages: [{ jour: 1, ouverture: '08:00', fermeture: '14:00' }, { jour: 1, ouverture: '12:00', fermeture: '20:00' }] } });
verifier(r.s === 400, 'plages qui se chevauchent refusées', r);
r = await appel('POST', '/api/officine/horaires/exceptions', { jeton: ph1, json: { date: aujourdhui, fermee: true, libelle: 'Inventaire annuel' } });
verifier(r.s === 201 && r.d.fermee === true, 'exception : fermée aujourd\'hui', r);
const exc = r.d.id;
r = await appel('GET', `/api/pharmacies/${id1}/horaires`);
verifier(r.s === 200 && r.d.etat === 'FERMEE' && r.d.exceptions.some(e => e.libelle === 'Inventaire annuel'), 'l\'exception du jour prime : FERMEE', r.d);
r = await appel('GET', `/api/pharmacies/${id1}/details`);
verifier(r.d.etat === 'FERMEE', 'état aussi sur /details', r.d.etat);
r = await appel('DELETE', `/api/officine/horaires/exceptions/${exc}`, { jeton: ph2 });
verifier(r.s === 404, 'une autre officine ne supprime pas l\'exception', r);
r = await appel('DELETE', `/api/officine/horaires/exceptions/${exc}`, { jeton: ph1 });
verifier(r.s === 204, 'exception supprimée', r);
r = await appel('GET', `/api/pharmacies/${id1}`);
verifier(r.d.etat === 'OUVERTE', 'de nouveau OUVERTE', r.d.etat);

// ---------- 9. PHA-03 : gardes validées par l'administration ----------
r = await appel('POST', '/api/officine/gardes', { jeton: ph2, json: { debut: douala(-60), fin: douala(11 * 60) } });
verifier(r.s === 201 && r.d.statut === 'EN_ATTENTE', 'demande de garde EN_ATTENTE', r);
const g1 = r.d.id;
r = await appel('GET', `/api/pharmacies/${id2}`);
verifier(r.d.etat === 'INCONNU' && r.d.estDeGarde === false, 'une garde non validée ne compte pas', r.d);
r = await appel('POST', '/api/officine/gardes', { jeton: ph2, json: { debut: douala(60), fin: douala(120) } });
verifier(r.s === 409, 'demande qui chevauche une autre → 409', r);
r = await appel('GET', '/api/notifications/me', { jeton: admin });
verifier((r.d || []).some(n => n.message.startsWith('Garde à valider : Pharmacie Bloc2-2')), 'admin notifié de la demande', (r.d || []).map(n => n.message).slice(0, 3));
r = await appel('GET', '/api/admin/gardes', { jeton: admin });
verifier(r.s === 200 && r.d.contenu.some(g => g.id === g1 && g.pharmacieNom), 'liste admin des gardes en attente (paginée)', r.d);
r = await appel('POST', `/api/admin/gardes/${g1}/valider`, { jeton: ph2 });
verifier(r.s === 403, 'une officine ne valide pas sa garde', r);
r = await appel('POST', `/api/admin/gardes/${g1}/valider`, { jeton: admin });
verifier(r.s === 200 && r.d.statut === 'VALIDEE', 'admin valide la garde', r);
r = await appel('POST', `/api/admin/gardes/${g1}/valider`, { jeton: admin });
verifier(r.s === 409, 'double validation → 409', r);
r = await appel('GET', `/api/pharmacies/${id2}/details`);
verifier(r.d.etat === 'DE_GARDE' && r.d.garde === true, 'garde validée en cours : DE_GARDE (et « garde » = true)', { etat: r.d.etat, garde: r.d.garde });
r = await appel('GET', `/api/pharmacies/de-garde?date=${aujourdhui}`);
verifier(r.s === 200 && r.d.some(g => g.pharmacieId === id2) && !r.d.some(g => g.pharmacieId === id1), 'liste publique des officines de garde', r.d);
r = await appel('GET', `/api/recherche?q=${q(nomA)}&quartier=${q('mvog-ada')}`);
verifier(r.d.contenu[0]?.etat === 'DE_GARDE', 'état DE_GARDE dans la recherche', r.d.contenu[0]);

r = await appel('POST', '/api/officine/gardes', { jeton: ph1, json: { debut: douala(24 * 60), fin: douala(36 * 60) } });
const g2 = r.d.id;
r = await appel('POST', `/api/admin/gardes/${g2}/rejeter`, { jeton: admin, json: {} });
verifier(r.s === 400, 'rejet sans motif refusé', r);
r = await appel('POST', `/api/admin/gardes/${g2}/rejeter`, { jeton: admin, json: { motif: 'Pas votre tour de garde' } });
verifier(r.s === 200 && r.d.statut === 'REJETEE' && r.d.motifRejet === 'Pas votre tour de garde', 'garde rejetée avec motif', r);
r = await appel('GET', '/api/notifications/me', { jeton: ph1 });
verifier((r.d || []).some(n => n.message.includes('refusée : Pas votre tour de garde')), 'officine notifiée du rejet', (r.d || []).map(n => n.message).slice(0, 3));

r = await appel('POST', `/api/officine/gardes/${g1}/annuler`, { jeton: ph1 });
verifier(r.s === 404, 'une autre officine n\'annule pas la garde', r);
r = await appel('POST', `/api/officine/gardes/${g1}/annuler`, { jeton: ph2 });
verifier(r.s === 200 && r.d.statut === 'ANNULEE', 'garde annulée par son officine', r);
r = await appel('GET', `/api/pharmacies/${id2}`);
verifier(r.d.etat === 'INCONNU', 'plus de garde : retour à INCONNU', r.d.etat);

console.log(`\n${ok} OK, ${ko} échec(s)`);
process.exit(ko ? 1 : 0);
