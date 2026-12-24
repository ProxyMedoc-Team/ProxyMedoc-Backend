// Usage : node scripts/e2e-bloc7.mjs [http://localhost:18080]
// Backend lancé en mode développement (DEV_AUTH_ENABLED=true) avec ADMIN_EMAILS=admin.e2e@test.cm,
// et SANS clé Kernel (KERNEL_API_KEY vide) : sinon les inscriptions créeraient de vrais comptes Yowyob.
// Crée des comptes et des données de test : à lancer sur une base (ou un schéma) jetable, jamais en production.
// Les seuils d'anonymat se vérifient sur une base neuve (une seule officine validée).
// Bloc 7 (administration et conformité) : signalements (SIG-01), exports CSV de l'officine (CNF-03),
// tableau de bord anonyme (ADM-01), export des données du patient (CNF-01), effacement (CNF-02).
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
  return { s: r.status, d, h: r.headers };
}

const pdf = () => new Blob(['%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n'], { type: 'application/pdf' });
const run = Date.now().toString(36);
/** Les notifications partent par l'outbox du bloc 5, distribuée toutes les 2 s. */
const distribution = () => new Promise(res => setTimeout(res, 3500));
const notifications = async (jeton) => ((await appel('GET', '/api/notifications/me', { jeton })).d?.contenu || []).map(n => n.message);

// ---------- Préparation : admin, cinq patients, une officine validée et une offre ----------
await appel('POST', '/api/auth/register', { json: { role: 'patient', nom: 'Admin', email: 'admin.e2e@test.cm', password: MDP } });
let r = await appel('POST', '/api/auth/login', { json: { email: 'admin.e2e@test.cm', password: MDP } });
const admin = r.d.token;
verifier(!!admin, 'connexion admin', r);

const patients = [];
for (let i = 1; i <= 5; i++) {
  r = await appel('POST', '/api/auth/register', { json: { role: 'patient', nom: 'Patient' + i, prenom: 'E2E', email: `p${i}.${run}@test.cm`, phone: '69000000' + i, password: MDP } });
  verifier(r.s === 200 && r.d.token, 'inscription patient ' + i, r);
  patients.push({ jeton: r.d.token, id: r.d.user.id, email: `p${i}.${run}@test.cm` });
}
const [p1, p2, p3] = patients;

const f = new FormData();
Object.entries({ role: 'pharmacie', nom: 'Titulaire', prenom: 'E2E', email: `pharma.${run}@test.cm`, phone: '690000091', password: MDP,
  pharmacyName: `Pharmacie Bloc7 ${run}`, pharmacyPhone: '690000081', licence: 'LIC-B7', rue: 'Rue 7', quartier: 'Bastos', ville: 'Yaoundé',
  latitude: '3.8930', longitude: '11.5130', horaires: '08h-20h' }).forEach(([k, v]) => f.append(k, v));
f.append('agrementMinsante', pdf(), 'agrement.pdf');
f.append('fichierRc', pdf(), 'rc.pdf');
r = await appel('POST', '/api/auth/register', { form: f });
verifier(r.s === 200 && r.d.pharmacy?.id, 'inscription du titulaire', r);
const titulaire = r.d.token, officineId = r.d.pharmacy.id;
r = await appel('PATCH', `/api/pharmacies/${officineId}/status`, { jeton: admin, json: { statut: 'VALIDEE' } });
verifier(r.s === 200, 'officine validée', r);

const produit = 'Bloc7ine' + run;
r = await appel('POST', '/api/officine/offres', { jeton: titulaire, json: { denomination: produit, dosage: '500 mg', formeGalenique: 'gélule', prix: 1500, quantiteInitiale: 12, seuilAlerte: 3 } });
verifier(r.s === 201, 'offre créée', r);
const offreId = r.d.medicamentId;
r = await appel('POST', '/api/officine/offres', { jeton: titulaire, json: { denomination: '=HYPERLINK("http://x")', prix: 100, quantiteInitiale: 1 } });
verifier(r.s === 201, 'offre au nom piégé (formule) créée', r);

// ---------- 1. SIG-01 : signalements ----------
r = await appel('POST', '/api/signalements', { jeton: p1.jeton, json: { pharmacieId: officineId, type: 'PRIX', offreId, message: 'Le prix affiché ne correspond pas' } });
verifier(r.s === 201 && r.d.statut === 'OUVERT' && r.d.type === 'PRIX', 'le patient signale un prix faux', r);
const sigId = r.d.id;
r = await appel('POST', '/api/signalements', { jeton: p1.jeton, json: { pharmacieId: officineId, type: 'ADRESSE', message: 'x' } });
verifier(r.s === 400, 'type inconnu : 400', r);
r = await appel('POST', '/api/signalements', { jeton: p1.jeton, json: { pharmacieId: 999999, type: 'PRIX', message: 'x' } });
verifier(r.s === 404, 'officine inconnue : 404', r);
r = await appel('POST', '/api/signalements', { jeton: p1.jeton, json: { pharmacieId: officineId, type: 'STOCK', offreId: 999999, message: 'x' } });
verifier(r.s === 404, 'offre hors du catalogue de l\'officine : 404', r);
r = await appel('POST', '/api/signalements', { jeton: titulaire, json: { pharmacieId: officineId, type: 'PRIX', message: 'x' } });
verifier(r.s === 403, 'un pharmacien ne signale pas : 403', r);

r = await appel('GET', '/api/officine/signalements?statut=OUVERT', { jeton: titulaire });
const vu = (r.d.contenu || []).find(s => s.id === sigId);
verifier(r.s === 200 && vu && vu.message.includes('prix'), 'l\'officine voit le signalement', r);
verifier(vu && !('patientId' in vu) && !JSON.stringify(vu).includes('Patient1'), 'sans l\'identité du patient', vu);
await distribution();
verifier((await notifications(titulaire)).some(m => m.includes(`signalement n°${sigId}`)), 'officine prévenue du signalement');
r = await appel('GET', '/api/officine/signalements', { jeton: p1.jeton });
verifier(r.s === 403, 'un patient ne lit pas les signalements d\'une officine : 403', r);

r = await appel('POST', `/api/officine/signalements/${sigId}/traiter`, { jeton: titulaire, json: { reponse: 'Prix corrigé, merci' } });
verifier(r.s === 200 && r.d.statut === 'TRAITE' && r.d.reponse === 'Prix corrigé, merci', 'l\'officine répond', r);
r = await appel('POST', `/api/officine/signalements/${sigId}/traiter`, { jeton: titulaire, json: { reponse: 'Encore' } });
verifier(r.s === 409, 'deuxième réponse : 409', r);
r = await appel('GET', '/api/signalements/me', { jeton: p1.jeton });
verifier(r.s === 200 && r.d.some(s => s.id === sigId && s.reponse === 'Prix corrigé, merci'), 'le patient lit la réponse', r);
r = await appel('GET', '/api/signalements/me', { jeton: p2.jeton });
verifier(r.s === 200 && !r.d.some(s => s.id === sigId), 'un autre patient ne le voit pas', r);
await distribution();
verifier((await notifications(p1.jeton)).some(m => m.includes(`signalement n°${sigId}`)), 'patient prévenu de la réponse');

// ---------- 2. CNF-03 : exports CSV de l'officine ----------
let res = await fetch(B + '/api/officine/exports/stock.csv', { headers: { Authorization: 'Bearer ' + titulaire } });
let csv = await res.text();
const brut = new Uint8Array(await (await fetch(B + '/api/officine/exports/stock.csv', { headers: { Authorization: 'Bearer ' + titulaire } })).arrayBuffer());
verifier(res.status === 200 && (res.headers.get('content-type') || '').startsWith('text/csv'), 'export du stock en CSV', res.status);
verifier(brut[0] === 0xEF && brut[1] === 0xBB && brut[2] === 0xBF, 'UTF-8 avec BOM (Excel)', Array.from(brut.slice(0, 3)));
verifier((res.headers.get('content-disposition') || '').includes('attachment'), 'téléchargé comme fichier', res.headers.get('content-disposition'));
const lignes = csv.replace(/^\uFEFF/, '').trim().split('\r\n');
verifier(lignes[0].startsWith('medicamentId;denomination;dosage;forme;physique'), 'en-tête du stock', lignes[0]);
verifier(lignes.some(l => l.includes(produit) && l.includes(';12;0;12;')), 'quantités de l\'offre (physique, bloqué, disponible)', lignes);
verifier(lignes.some(l => l.includes("'=HYPERLINK")), 'formule neutralisée (injection CSV)', lignes);
res = await fetch(B + '/api/officine/exports/recus.csv?du=2027-01-01&au=2027-12-31', { headers: { Authorization: 'Bearer ' + titulaire } });
csv = await res.text();
verifier(res.status === 200 && csv.replace(/^\uFEFF/, '').trim() === 'numero;emisLe;reservationId;produit;quantite;prixUnitaireXaf;montantXaf',
  'export des reçus : en-tête seul tant que le bloc 4 n\'émet pas de reçus', csv);
r = await appel('GET', '/api/officine/exports/recus.csv?du=2027-02-01&au=2027-01-01', { jeton: titulaire });
verifier(r.s === 400, 'période inversée : 400', r);
r = await appel('GET', '/api/officine/exports/stock.csv', { jeton: p1.jeton });
verifier(r.s === 403, 'un patient n\'exporte pas : 403', r);
r = await appel('GET', '/api/officine/exports/stock.csv', { jeton: admin });
verifier(r.s === 403, 'l\'admin n\'exporte pas le stock d\'une officine : 403', r);

// ---------- 3. ADM-01 : tableau de bord anonyme ----------
for (const p of patients) {
  await appel('GET', '/api/recherche?q=' + encodeURIComponent(produit.toUpperCase()), { jeton: p.jeton });
}
await appel('GET', '/api/recherche?q=rare' + run, { jeton: p1.jeton });
r = await appel('GET', '/api/admin/stats', { jeton: admin });
verifier(r.s === 200 && r.d.seuilAnonymat === 5, 'tableau de bord (seuil 5)', r);
verifier(r.d.patients >= 5, 'nombre de patients affiché (au moins 5)', r.d.patients);
verifier(r.d.pharmacies.validees === null && r.d.masques.includes('pharmacies.validees'), 'une seule officine validée : chiffre masqué', r.d.pharmacies);
const top = (r.d.plusRecherches30j || []).find(t => t.terme === produit.toLowerCase());
verifier(top && top.personnes === 5, 'terme cherché par 5 patients : affiché', r.d.plusRecherches30j);
verifier(!(r.d.plusRecherches30j || []).some(t => t.terme.startsWith('rare')), 'terme cherché par 1 patient : absent', r.d.plusRecherches30j);
verifier(typeof r.d.ordonnances === 'object' && typeof r.d.reservations === 'object', 'ordonnances et réservations par statut', r.d);
r = await appel('GET', '/api/admin/stats', { jeton: titulaire });
verifier(r.s === 403, 'tableau de bord réservé à l\'admin', r);

// ---------- 4. CNF-01 : export des données du patient ----------
r = await appel('GET', '/api/patients/me/export', { jeton: p1.jeton });
verifier(r.s === 200 && r.d.format === 1 && r.d.profil?.email === p1.email, 'export JSON du patient', r);
verifier(['ordonnances', 'ordonnancesPapier', 'reservations', 'alertes', 'signalements', 'demandesEffacement', 'notifications', 'recus']
  .every(k => Array.isArray(r.d[k])), 'toutes les sections présentes', Object.keys(r.d));
verifier(r.d.signalements.some(s => s.id === sigId) && r.d.notifications.length > 0, 'ses signalements et notifications', r.d.signalements);
verifier((r.h.get('content-disposition') || '').includes('attachment'), 'téléchargé comme fichier', r.h.get('content-disposition'));
r = await appel('GET', '/api/patients/me/export', { jeton: titulaire });
verifier(r.s === 403, 'un pharmacien n\'exporte pas de données patient : 403', r);

// ---------- 5. CNF-02 : effacement ----------
r = await appel('POST', '/api/patients/me/effacement', { jeton: p2.jeton, json: { motif: 'Je quitte ProxyMédoc' } });
verifier(r.s === 201 && r.d.statut === 'EN_ATTENTE', 'le patient demande l\'effacement', r);
const effaceP2 = r.d.id;
r = await appel('POST', '/api/patients/me/effacement', { jeton: p2.jeton, json: {} });
verifier(r.s === 409, 'une seule demande en attente : 409', r);
r = await appel('POST', '/api/patients/me/effacement', { jeton: p3.jeton });
verifier(r.s === 201, 'un autre patient demande aussi', r);
const effaceP3 = r.d.id;
await distribution();
verifier((await notifications(admin)).some(m => m.includes(`effacement de données n°${effaceP2}`)), 'admins prévenus');

r = await appel('GET', '/api/admin/effacements?statut=EN_ATTENTE', { jeton: admin });
verifier(r.s === 200 && r.d.contenu.some(d => d.id === effaceP2), 'l\'admin voit les demandes en attente', r);
r = await appel('GET', '/api/admin/effacements', { jeton: p2.jeton });
verifier(r.s === 403, 'un patient ne voit pas les demandes : 403', r);
r = await appel('POST', `/api/admin/effacements/${effaceP3}/decider`, { jeton: admin, json: { decision: 'REFUSER' } });
verifier(r.s === 400, 'décision sans motif : 400', r);
r = await appel('POST', `/api/admin/effacements/${effaceP3}/decider`, { jeton: admin, json: { decision: 'REFUSER', motif: 'Une délivrance est en cours' } });
verifier(r.s === 200 && r.d.statut === 'REFUSEE', 'refus motivé', r);
await distribution();
verifier((await notifications(p3.jeton)).some(m => m.includes(`effacement n°${effaceP3} a été refusée`)), 'le patient est prévenu du refus');
r = await appel('GET', '/api/patients/me/effacements', { jeton: p3.jeton });
verifier(r.s === 200 && r.d[0].motifDecision === 'Une délivrance est en cours', 'il lit le motif', r);

await appel('POST', '/api/alertes', { jeton: p2.jeton, json: { denomination: produit, lat: 3.89, lon: 11.51, rayonKm: 5 } });
r = await appel('POST', `/api/admin/effacements/${effaceP2}/decider`, { jeton: admin, json: { decision: 'ACCEPTER', motif: 'Aucune obligation de conservation en cours' } });
verifier(r.s === 200 && r.d.statut === 'ACCEPTEE', 'effacement accepté', r);
r = await appel('POST', `/api/admin/effacements/${effaceP2}/decider`, { jeton: admin, json: { decision: 'REFUSER', motif: 'x' } });
verifier(r.s === 409, 'déjà décidée : 409', r);
r = await appel('GET', '/api/auth/me', { jeton: p2.jeton });
verifier(r.s === 403 && String(r.d.message).includes('supprimé'), 'le compte effacé n\'a plus de profil', r);
r = await appel('GET', '/api/patients/me/export', { jeton: p2.jeton });
verifier(r.s === 403, 'il ne peut plus exporter', r);
r = await appel('GET', '/api/alertes', { jeton: p2.jeton });
verifier(r.s === 403, 'ni consulter ses alertes', r);
r = await appel('POST', '/api/auth/login', { json: { email: p2.email, password: MDP } });
const reconnexion = r.d?.token;
r = reconnexion ? await appel('GET', '/api/patients/me', { jeton: reconnexion }) : { s: 403 };
verifier(r.s === 403, 'même après une nouvelle connexion', r);
r = await appel('POST', '/api/auth/register', { jeton: reconnexion, json: { role: 'patient', nom: 'Retour', email: p2.email, password: MDP } });
verifier(r.s >= 400, 'et il ne peut pas recréer de profil avec ce compte', r);

console.log(`\n${ok} OK, ${ko} échec(s)`);
process.exit(ko ? 1 : 0);
