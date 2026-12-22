// Usage : node scripts/e2e-bloc1.mjs [http://localhost:18080]
// Backend lancé en mode développement (DEV_AUTH_ENABLED=true) avec ADMIN_EMAILS=admin.e2e@test.cm,
// et SANS clé Kernel (KERNEL_API_KEY vide) : sinon les inscriptions créeraient de vrais comptes Yowyob.
// Crée des comptes et des données de test : à lancer sur une base (ou un schéma) jetable, jamais en production.
// Bloc 1 (comptes, rôles et droits) : agrément des officines (PHA-02), habilitations (IDN-04/05),
// profil patient (IDN-03), demande d'ouverture d'officine par un patient (PHA-01),
// personnel d'officine (IDN-06) et contexte actif (IDN-08).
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
  const type = r.headers.get('content-type') || '';
  const t = await r.text();
  let d; try { d = JSON.parse(t); } catch { d = t; }
  return { s: r.status, d, type };
}

const pdf = () => new Blob(['%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n'], { type: 'application/pdf' });
const run = Date.now().toString(36);
const dans = (jours) => new Date(Date.now() + jours * 864e5).toISOString().slice(0, 10);

// ---------- Préparation ----------
await appel('POST', '/api/auth/register', { json: { role: 'patient', nom: 'Admin', email: 'admin.e2e@test.cm', password: MDP } });
let r = await appel('POST', '/api/auth/login', { json: { email: 'admin.e2e@test.cm', password: MDP } });
const admin = r.d.token;
verifier(!!admin, 'connexion admin', r);
r = await appel('POST', '/api/auth/register', { json: { role: 'patient', nom: 'Mballa', prenom: 'Awa', email: `p.${run}@test.cm`, phone: '690000001', password: MDP } });
verifier(r.s === 200 && r.d.token, 'inscription patient', r);
const patient = r.d.token, patientId = r.d.user.id;
r = await appel('POST', '/api/auth/register', { json: { role: 'medecin', nom: 'Ndzi', prenom: 'Paul', email: `m.${run}@test.cm`, password: MDP } });
verifier(r.s === 200 && r.d.user?.role === 'medecin', 'inscription médecin', r);
const medecin = r.d.token;

// ---------- IDN-01 : vérification du contact (mode développement : le code est renvoyé dans codeDev) ----------
r = await appel('POST', '/api/auth/verify/renvoyer', { json: { canal: 'telephone', telephone: '+237690000001' } });
verifier(r.s === 200 && r.d.defi && /^\d{6}$/.test(r.d.codeDev) && r.d.expireDansSecondes > 0, 'code OTP envoyé par SMS (défi + code de dev)', r);
const defiSms = r.d.defi, codeSms = r.d.codeDev;
r = await appel('POST', '/api/auth/verify', { json: { canal: 'telephone', defi: defiSms, code: codeSms === '000000' ? '111111' : '000000' } });
verifier(r.s === 400, 'mauvais code : 400', r);
r = await appel('POST', '/api/auth/verify', { json: { canal: 'telephone', defi: defiSms, code: codeSms } });
verifier(r.s === 200 && r.d.success && r.d.canal === 'telephone', 'téléphone vérifié', r);
r = await appel('POST', '/api/auth/verify', { json: { canal: 'telephone', defi: defiSms, code: codeSms } });
verifier(r.s === 400, 'un code ne sert qu\'une fois', r);
r = await appel('POST', '/api/auth/verify/renvoyer', { json: { canal: 'email', email: `p.${run}@test.cm` } });
verifier(r.s === 200 && !r.d.defi && r.d.codeDev, 'lien de vérification envoyé par email', r);
r = await appel('POST', '/api/auth/verify', { json: { canal: 'email', token: r.d.codeDev } });
verifier(r.s === 200 && r.d.canal === 'email', 'email vérifié par le lien', r);
r = await appel('POST', '/api/auth/verify', { json: { canal: 'fax', code: '1' } });
verifier(r.s === 400, 'canal inconnu : 400', r);
r = await appel('POST', '/api/auth/verify/renvoyer', { json: { canal: 'telephone' } });
verifier(r.s === 400, 'téléphone manquant : 400', r);

async function officine(n) {
  const f = new FormData();
  Object.entries({ role: 'pharmacie', nom: 'Titulaire' + n, prenom: 'E2E', email: `t${n}.${run}@test.cm`, phone: '69000009' + n, password: MDP,
    pharmacyName: `Pharmacie Bloc1-${n} ${run}`, pharmacyPhone: '69000008' + n, licence: 'LIC-B1-' + n, rue: 'Rue ' + n, quartier: 'Bastos',
    ville: 'Yaoundé', latitude: '3.8930', longitude: '11.5130' }).forEach(([k, v]) => f.append(k, v));
  f.append('agrementMinsante', pdf(), 'agrement.pdf');
  f.append('fichierRc', pdf(), 'rc.pdf');
  const x = await appel('POST', '/api/auth/register', { form: f });
  verifier(x.s === 200 && x.d.pharmacy?.id, 'inscription titulaire ' + n + ' (officine EN_ATTENTE)', x);
  return [x.d.token, x.d.pharmacy.id];
}
const [t1, ph1] = await officine(1);
const [t2, ph2] = await officine(2);

// ---------- PHA-02 : agrément des officines ----------
r = await appel('GET', '/api/admin/pharmacies?taille=100', { jeton: admin });
verifier(r.s === 200 && r.d.contenu.some(p => p.id === ph1 && p.statut === 'EN_ATTENTE' && p.agrementMinsante),
  'file d\'attente admin : officine 1 EN_ATTENTE, avec ses documents', r.d);
r = await appel('GET', '/api/admin/pharmacies', { jeton: t1 });
verifier(r.s === 403, 'un titulaire ne voit pas la file d\'attente', r);
r = await appel('POST', `/api/admin/pharmacies/${ph1}/suspendre`, { jeton: admin, json: { motif: 'x' } });
verifier(r.s === 409, 'on ne suspend pas une officine en attente (409)', r);
r = await appel('POST', `/api/admin/pharmacies/${ph1}/rejeter`, { jeton: admin, json: {} });
verifier(r.s === 400, 'rejet sans motif refusé', r);
r = await appel('POST', `/api/admin/pharmacies/${ph1}/valider`, { jeton: admin });
verifier(r.s === 200 && r.d.statut === 'VALIDEE' && r.d.statutMajLe, 'officine 1 validée', r);
r = await appel('POST', `/api/admin/pharmacies/${ph1}/valider`, { jeton: admin });
verifier(r.s === 409, 'double validation → 409', r);
r = await appel('GET', '/api/pharmacies');
verifier(r.d.some(p => p.id === ph1), 'officine validée visible du public', r.d.length);
r = await appel('POST', `/api/admin/pharmacies/${ph1}/suspendre`, { jeton: admin, json: { motif: '  ' } });
verifier(r.s === 400, 'suspension sans motif refusée', r);
r = await appel('POST', `/api/admin/pharmacies/${ph1}/suspendre`, { jeton: admin, json: { motif: 'Agrément périmé' } });
verifier(r.s === 200 && r.d.statut === 'SUSPENDUE' && r.d.motifStatut === 'Agrément périmé', 'officine 1 suspendue avec motif', r);
r = await appel('GET', '/api/pharmacies');
verifier(!r.d.some(p => p.id === ph1), 'officine suspendue absente du public', r.d.length);
r = await appel('GET', `/api/pharmacies/${ph1}`);
verifier(r.s === 404, 'fiche publique d\'une officine suspendue → 404', r);
r = await appel('GET', '/api/pharmacies/me', { jeton: t1 });
verifier(r.s === 200 && r.d.motifStatut === 'Agrément périmé', 'le titulaire voit le motif de la suspension', r.d);
r = await appel('GET', '/api/notifications/me', { jeton: t1 });
const notifs = Array.isArray(r.d) ? r.d : (r.d.contenu || r.d.notifications || []);
verifier(JSON.stringify(notifs).includes('Agrément périmé'), 'le titulaire est notifié de la suspension', r.d);
r = await appel('POST', `/api/admin/pharmacies/${ph1}/rouvrir`, { jeton: admin });
verifier(r.s === 200 && r.d.statut === 'VALIDEE', 'officine 1 rouverte', r);
r = await appel('GET', '/api/admin/pharmacies?statut=VALIDEE&taille=100', { jeton: admin });
verifier(r.d.contenu.some(p => p.id === ph1), 'filtre statut=VALIDEE', r.d);
// Ancienne route (interface d'administration actuelle) : mêmes règles, motif facultatif.
r = await appel('PATCH', `/api/pharmacies/${ph2}/status`, { jeton: admin, json: { statut: 'SUSPENDUE' } });
verifier(r.s === 409, 'ancienne route : suspendre une officine en attente → 409', r);
r = await appel('PATCH', `/api/pharmacies/${ph2}/status`, { jeton: admin, json: { statut: 'REJETEE' } });
verifier(r.s === 200 && r.d.pharmacy?.statut === 'rejetee', 'ancienne route : rejet sans motif accepté', r);
r = await appel('POST', `/api/admin/pharmacies/${ph2}/valider`, { jeton: admin });
verifier(r.s === 409, 'une officine rejetée ne se valide plus', r);
r = await appel('GET', '/api/admin/pharmacies?statut=nimporte', { jeton: admin });
verifier(r.s === 400, 'statut de filtre inconnu → 400', r);

// ---------- IDN-04 : demandes d'habilitation ----------
function demande(numero, nbPieces = 1, type) {
  const f = new FormData();
  if (numero !== undefined) f.append('numero', numero);
  if (type) f.append('type', type);
  for (let i = 0; i < nbPieces; i++) f.append('pieces', pdf(), `piece${i}.pdf`);
  return f;
}
r = await appel('POST', '/api/habilitations', { jeton: patient, form: demande('X') });
verifier(r.s === 403, 'un patient ne demande pas d\'habilitation', r);
r = await appel('POST', '/api/habilitations', { jeton: medecin, form: demande('OMC-1', 0) });
verifier(r.s === 400, 'demande sans pièce refusée', r);
r = await appel('POST', '/api/habilitations', { jeton: medecin, form: demande('OMC-1', 1, 'PHARMACIEN_TITULAIRE') });
verifier(r.s === 400, 'un médecin ne demande pas une habilitation de pharmacien', r);
r = await appel('POST', '/api/habilitations', { jeton: medecin, form: demande('OMC-' + run, 2) });
verifier(r.s === 200 && r.d.statut === 'DEMANDEE' && r.d.type === 'MEDECIN' && r.d.nombrePieces === 2 && !('pieces' in r.d),
  'demande du médecin (2 pièces), sans lien vers les fichiers', r);
const habMedecin = r.d.id;
r = await appel('POST', '/api/habilitations', { jeton: medecin, form: demande('OMC-2') });
verifier(r.s === 409, 'une seule demande en cours', r);
r = await appel('GET', '/api/habilitations/me', { jeton: medecin });
verifier(r.s === 200 && r.d.length === 1 && r.d[0].id === habMedecin, 'le médecin voit sa demande', r);
r = await appel('POST', '/api/habilitations', { jeton: t1, form: demande('ONPC-' + run) });
verifier(r.s === 200 && r.d.type === 'PHARMACIEN_TITULAIRE', 'demande du pharmacien titulaire', r);
const habPharma = r.d.id;

// Le médecin non habilité ne peut pas émettre.
r = await appel('POST', '/api/officine/offres', { jeton: t1, json: { denomination: 'Amoxicilline ' + run, dosage: '500 mg', formeGalenique: 'gélule', prix: 1500, quantiteInitiale: 10 } });
verifier(r.s === 201, 'offre de référence pour l\'ordonnance', r);
const medId = r.d.id;
async function brouillon() {
  let x = await appel('POST', '/api/prescriptions', { jeton: medecin, json: { patientId } });
  const id = x.d.id;
  x = await appel('PUT', `/api/prescriptions/${id}/lignes`, { jeton: medecin, json: { version: x.d.version,
    lignes: [{ referentielId: medId, posologie: '1 gélule 3 fois par jour', duree: '7 jours', quantite: 2, unite: 'boîte' }] } });
  return [id, x.d.version, x.s];
}
let [p1, v1, s1] = await brouillon();
verifier(s1 === 200, 'brouillon d\'ordonnance', s1);
await appel('POST', `/api/officine/offres/${medId}/desactiver`, { jeton: t1 });
r = await appel('POST', '/api/prescriptions', { jeton: medecin, json: { patientId } });
r = await appel('PUT', `/api/prescriptions/${r.d.id}/lignes`, { jeton: medecin, json: { version: r.d.version,
  lignes: [{ referentielId: medId, posologie: '1 gélule', quantite: 1, unite: 'boîte' }] } });
verifier(r.s === 400, 'offre désactivée : plus prescriptible', r);
r = await appel('POST', `/api/officine/offres/${medId}/reactiver`, { jeton: t1 });
verifier(r.s === 200, 'offre réactivée', r);
r = await appel('POST', `/api/prescriptions/${p1}/emettre`, { jeton: medecin, json: { version: v1 } });
verifier(r.s === 403, 'médecin non habilité : émission refusée', r);

// ---------- IDN-05 : décisions de l'administrateur ----------
r = await appel('GET', '/api/admin/habilitations?taille=100', { jeton: admin });
const hm = r.d.contenu?.find(h => h.id === habMedecin);
verifier(r.s === 200 && hm && hm.titulaire?.email === `m.${run}@test.cm` && hm.pieces?.length === 2,
  'file d\'attente : la demande, son titulaire et ses 2 pièces', r.d);
r = await appel('GET', hm.pieces[0], { jeton: admin });
verifier(r.s === 200 && r.type.includes('pdf') && String(r.d).startsWith('%PDF'), 'l\'admin ouvre la pièce 1', r.type);
r = await appel('GET', `/api/admin/habilitations/${habMedecin}/pieces/3`, { jeton: admin });
verifier(r.s === 404, 'pièce inexistante → 404', r);
r = await appel('GET', hm.pieces[0], { jeton: medecin });
verifier(r.s === 403, 'le médecin n\'ouvre pas les pièces par la route admin', r);
r = await appel('POST', `/api/admin/habilitations/${habMedecin}/valider`, { jeton: admin, json: {} });
verifier(r.s === 400, 'validation sans date d\'expiration refusée', r);
r = await appel('POST', `/api/admin/habilitations/${habMedecin}/valider`, { jeton: admin, json: { dateExpiration: dans(-1) } });
verifier(r.s === 400, 'date d\'expiration passée refusée', r);
r = await appel('POST', `/api/admin/habilitations/${habMedecin}/suspendre`, { jeton: admin, json: { motif: 'x' } });
verifier(r.s === 409, 'on ne suspend pas une demande', r);
r = await appel('POST', `/api/admin/habilitations/${habMedecin}/valider`, { jeton: admin, json: { dateExpiration: dans(365) } });
verifier(r.s === 200 && r.d.statut === 'VALIDEE' && r.d.valide && r.d.dateExpiration === dans(365), 'habilitation du médecin validée 1 an', r);
r = await appel('POST', `/api/admin/habilitations/${habMedecin}/valider`, { jeton: admin, json: { dateExpiration: dans(365) } });
verifier(r.s === 409, 'double validation → 409', r);
r = await appel('POST', `/api/prescriptions/${p1}/emettre`, { jeton: medecin, json: { version: v1 } });
verifier(r.s === 200 && r.d.statut === 'EMISE', 'médecin habilité : ordonnance émise', r);
r = await appel('POST', `/api/admin/habilitations/${habMedecin}/suspendre`, { jeton: admin, json: { motif: 'Enquête de l\'Ordre' } });
verifier(r.s === 200 && r.d.statut === 'SUSPENDUE' && !r.d.valide, 'habilitation suspendue', r);
[p1, v1] = await brouillon();
r = await appel('POST', `/api/prescriptions/${p1}/emettre`, { jeton: medecin, json: { version: v1 } });
verifier(r.s === 403, 'suspendu : émission bloquée immédiatement', r);
r = await appel('GET', '/api/notifications/me', { jeton: medecin });
verifier(JSON.stringify(r.d).includes('Enquête de l'), 'le médecin est notifié de la suspension', r.d);
r = await appel('POST', `/api/admin/habilitations/${habMedecin}/reactiver`, { jeton: admin });
verifier(r.s === 200 && r.d.statut === 'VALIDEE', 'habilitation réactivée', r);
r = await appel('POST', `/api/prescriptions/${p1}/emettre`, { jeton: medecin, json: { version: v1 } });
verifier(r.s === 200, 'réactivé : émission de nouveau possible', r);

// ---------- Correspondance des médicaments entre catalogues (ordonnance transmise à une autre officine) ----------
const [t3, ph3] = await officine(3);
r = await appel('POST', `/api/admin/pharmacies/${ph3}/valider`, { jeton: admin });
verifier(r.s === 200, 'officine 3 validée', r);
r = await appel('POST', '/api/officine/offres', { jeton: t3, json: { denomination: 'AMOXICILLINE  ' + run.toUpperCase(), dosage: '500MG', formeGalenique: 'Gelule', prix: 1400, quantiteInitiale: 6 } });
verifier(r.s === 201, 'officine 3 : le même produit, saisi autrement', r);
const medId3 = r.d.id;
r = await appel('POST', '/api/officine/offres', { jeton: t3, json: { denomination: 'Amoxicilline ' + run, dosage: '1 g', formeGalenique: 'gélule', prix: 2000, quantiteInitiale: 3 } });
verifier(r.s === 201, 'officine 3 : autre dosage, autre produit', r);
r = await appel('POST', '/api/officine/offres', { jeton: t3, json: { denomination: 'amoxicilline ' + run, dosage: '500 mg', formeGalenique: 'gélule', prix: 1, quantiteInitiale: 1 } });
verifier(r.s === 400, 'même clé (casse, accents, espaces) : doublon refusé dans le catalogue', r);
r = await appel('GET', `/api/prescriptions/${p1}/correspondances`, { jeton: t3 });
verifier(r.s === 404, 'ordonnance pas encore transmise : 404', r);
r = await appel('POST', `/api/prescriptions/${p1}/partages`, { jeton: patient, json: { pharmacieId: ph3 } });
verifier(r.s === 200, 'ordonnance transmise à l\'officine 3', r);
r = await appel('GET', `/api/prescriptions/${p1}/correspondances`, { jeton: t3 });
verifier(r.s === 200 && r.d.length === 1 && r.d[0].offre?.medicamentId === medId3 && r.d[0].offre.prix === 1400 && r.d[0].reliquat === 2,
  'la ligne retrouve le même produit dans le catalogue de l\'officine 3', r.d);
r = await appel('GET', `/api/prescriptions/${p1}/correspondances`, { jeton: patient });
verifier(r.s === 403, 'correspondances réservées à l\'officine', r);
r = await appel('GET', `/api/prescriptions/${p1}/correspondances`, { jeton: t1 });
verifier(r.s === 404, 'une officine à qui l\'ordonnance n\'est pas transmise : 404', r);
await appel('POST', `/api/officine/offres/${medId3}/desactiver`, { jeton: t3 });
r = await appel('GET', `/api/prescriptions/${p1}/correspondances`, { jeton: t3 });
verifier(r.s === 200 && r.d[0].offre === null, 'offre désactivée : plus de correspondance', r.d);

// ---------- REC-03 : officines qui couvrent l'ordonnance du patient ----------
r = await appel('GET', `/api/recherche/ordonnance/${p1}?lat=3.8930&lon=11.5130`, { jeton: patient });
verifier(r.s === 200 && r.d.some(c => c.pharmacieId === ph1 && c.complete && c.prixTotal === 3000) && !r.d.some(c => c.pharmacieId === ph3),
  'REC-03 : l\'officine 1 couvre l\'ordonnance (2 × 1500 F) ; l\'offre désactivée de l\'officine 3 ne compte pas', r.d);
verifier(r.d.every(c => c.lignes.every(l => !('disponible' in l) && !('stock' in l))), 'REC-03 : aucune quantité en stock dans la réponse (STK-04)', r.d);
await appel('POST', `/api/officine/offres/${medId3}/reactiver`, { jeton: t3 });
r = await appel('GET', `/api/recherche/ordonnance/${p1}`, { jeton: patient });
const c3 = r.d.find(c => c.pharmacieId === ph3);
verifier(r.s === 200 && c3?.complete && c3.lignes[0].medicamentId === medId3 && c3.lignes[0].indicateur && c3.prixTotal === 2800,
  'REC-03 : l\'officine 3, qui a saisi le produit autrement, couvre aussi (2 × 1400 F)', r.d);
verifier(r.d.findIndex(c => c.pharmacieId === ph3) < r.d.findIndex(c => c.pharmacieId === ph1), 'REC-03 : sans position, la moins chère d\'abord', r.d.map(c => c.pharmacieId));
r = await appel('GET', `/api/recherche/ordonnance/${p1}`, { jeton: medecin });
verifier(r.s === 403, 'REC-03 : réservé au patient', r);
r = await appel('GET', `/api/recherche/ordonnance/${p1}`);
verifier(r.s === 401, 'REC-03 : connexion requise', r);
r = await appel('POST', `/api/admin/habilitations/${habPharma}/rejeter`, { jeton: admin, json: {} });
verifier(r.s === 400, 'rejet sans motif refusé', r);
r = await appel('POST', `/api/admin/habilitations/${habPharma}/rejeter`, { jeton: admin, json: { motif: 'Numéro introuvable à l\'Ordre' } });
verifier(r.s === 200 && r.d.statut === 'REJETEE' && r.d.motif.startsWith('Numéro'), 'habilitation du pharmacien rejetée', r);
r = await appel('POST', '/api/habilitations', { jeton: t1, form: demande('ONPC-bis-' + run) });
verifier(r.s === 200 && r.d.statut === 'DEMANDEE', 'après un rejet, nouvelle demande possible', r);
r = await appel('GET', '/api/admin/habilitations?statut=REJETEE&taille=100', { jeton: admin });
verifier(r.d.contenu.some(h => h.id === habPharma), 'filtre statut=REJETEE', r.d);
r = await appel('GET', '/api/admin/habilitations', { jeton: medecin });
verifier(r.s === 403, 'la liste des habilitations est réservée à l\'admin', r);

// ---------- IDN-03 : profil patient ----------
r = await appel('GET', '/api/patients/me', { jeton: patient });
verifier(r.s === 200 && r.d.nom === 'Mballa' && r.d.email === `p.${run}@test.cm`, 'profil patient', r);
r = await appel('PUT', '/api/patients/me', { jeton: patient, json: { telephone: '+237 690 00 00 02', dateNaissance: '1995-03-14' } });
verifier(r.s === 200 && r.d.telephone === '+237 690 00 00 02' && r.d.dateNaissance === '1995-03-14' && r.d.nom === 'Mballa',
  'téléphone et date de naissance modifiés, nom inchangé', r);
r = await appel('PUT', '/api/patients/me', { jeton: patient, json: { dateNaissance: dans(10) } });
verifier(r.s === 400, 'date de naissance future refusée', r);
r = await appel('PUT', '/api/patients/me', { jeton: patient, json: { email: 'autre@test.cm', nom: 'Mballa' } });
r = await appel('GET', '/api/patients/me', { jeton: patient });
verifier(r.d.email === `p.${run}@test.cm`, 'l\'email du compte ne se modifie pas ici', r.d);
r = await appel('GET', '/api/patients/me', { jeton: medecin });
verifier(r.s === 403, 'profil patient réservé aux patients', r);

// ---------- PHA-01 : un patient demande l'ouverture d'une officine ----------
r = await appel('POST', '/api/auth/register', { json: { role: 'patient', nom: 'Fotso', prenom: 'Jean', email: `f.${run}@test.cm`, password: MDP } });
const futur = r.d.token;
function ouverture(nom, { lat = '3.8667', lon = '11.5167', rc = true } = {}) {
  const f = new FormData();
  Object.entries({ pharmacyName: nom, pharmacyPhone: '690000077', licence: 'LIC-PHA01', rue: 'Rue Foch', quartier: 'Centre',
    ville: 'Yaoundé', latitude: lat, longitude: lon }).forEach(([k, v]) => f.append(k, v));
  f.append('agrementMinsante', pdf(), 'agrement.pdf');
  if (rc) f.append('fichierRc', pdf(), 'rc.pdf');
  return f;
}
r = await appel('POST', '/api/pharmacies', { form: ouverture('X') });
verifier(r.s === 401, 'demande d\'officine sans être connecté → 401', r);
r = await appel('POST', '/api/pharmacies', { jeton: t1, form: ouverture('X') });
verifier(r.s === 403, 'un titulaire ne demande pas une seconde officine ici', r);
r = await appel('POST', '/api/pharmacies', { jeton: futur, form: ouverture('X', { rc: false }) });
verifier(r.s === 400, 'demande sans registre de commerce refusée', r);
r = await appel('POST', '/api/pharmacies', { jeton: futur, form: ouverture('X', { lat: '48.85', lon: '2.35' }) });
verifier(r.s === 400, 'officine hors du Cameroun refusée', r);
r = await appel('POST', '/api/pharmacies', { jeton: futur, form: ouverture('Pharmacie Foch ' + run) });
verifier(r.s === 201 && r.d.statut === 'EN_ATTENTE' && r.d.documentsFournis && !r.d.agrementMinsante,
  'demande d\'ouverture enregistrée (EN_ATTENTE, documents non exposés)', r);
const demande1 = r.d.id;
r = await appel('POST', '/api/pharmacies', { jeton: futur, form: ouverture('Doublon') });
verifier(r.s === 409, 'une seule demande en attente', r);
r = await appel('GET', '/api/pharmacies');
verifier(!r.d.some(p => p.id === demande1), 'officine demandée invisible du public', r.d.length);
r = await appel('POST', `/api/admin/pharmacies/${demande1}/rejeter`, { jeton: admin, json: { motif: 'RCCM illisible' } });
verifier(r.s === 200 && r.d.statut === 'REJETEE', 'demande rejetée par l\'admin', r);
r = await appel('GET', '/api/pharmacies/mes-demandes', { jeton: futur });
verifier(r.s === 200 && r.d[0]?.id === demande1 && r.d[0].motifStatut === 'RCCM illisible', 'le demandeur voit le motif du rejet', r.d);
r = await appel('GET', '/api/notifications/me', { jeton: futur });
verifier(JSON.stringify(r.d).includes('RCCM illisible'), 'le demandeur est notifié du rejet', r.d);
r = await appel('POST', '/api/pharmacies', { jeton: futur, form: ouverture('Pharmacie Foch bis ' + run) });
verifier(r.s === 201, 'après un rejet, nouvelle demande possible', r);
const demande2 = r.d.id;
r = await appel('GET', '/api/auth/me', { jeton: futur });
verifier(r.d.user?.role === 'patient', 'tant que ce n\'est pas validé, il reste patient', r.d);
r = await appel('POST', `/api/admin/pharmacies/${demande2}/valider`, { jeton: admin });
verifier(r.s === 200 && r.d.statut === 'VALIDEE', 'officine validée par l\'admin', r);
r = await appel('GET', '/api/auth/me', { jeton: futur });
verifier(r.d.user?.role === 'pharmacie', 'à la validation, le demandeur devient titulaire (rôle pharmacie)', r.d);
r = await appel('GET', '/api/pharmacies/me', { jeton: futur });
verifier(r.s === 200 && r.d.id === demande2, 'le nouveau titulaire gère son officine', r);
r = await appel('POST', '/api/habilitations', { jeton: futur, form: demande('ONPC-new-' + run) });
verifier(r.s === 200 && r.d.type === 'PHARMACIEN_TITULAIRE', 'le nouveau titulaire peut demander son habilitation', r);

// ---------- IDN-06 : personnel d'officine (officine 1, validée, titulaire t1) ----------
r = await appel('POST', '/api/auth/register', { json: { role: 'patient', nom: 'Etoa', prenom: 'Line', email: `prep.${run}@test.cm`, password: MDP } });
const prep = r.d.token;
r = await appel('GET', '/api/officine/personnel', { jeton: t1 });
verifier(r.s === 200 && r.d.length === 1 && r.d[0].fondateur && r.d[0].role === 'TITULAIRE', 'personnel : le titulaire fondateur', r.d);
r = await appel('GET', '/api/officine/personnel', { jeton: patient });
verifier(r.s === 403, 'un patient ne voit pas le personnel', r);
r = await appel('POST', '/api/officine/personnel', { jeton: t1, json: { email: `  PREP.${run}@Test.cm ` } });
verifier(r.s === 201 && r.d.statut === 'INVITE' && r.d.role === 'PREPARATEUR' && r.d.utilisateurId, 'invitation d\'un préparateur (compte existant)', r);
const invitationPrep = r.d.id;
r = await appel('POST', '/api/officine/personnel', { jeton: t1, json: { email: `prep.${run}@test.cm` } });
verifier(r.s === 409, 'invitation en double → 409', r);
r = await appel('POST', '/api/officine/personnel', { jeton: t1, json: { email: `m.${run}@test.cm` } });
verifier(r.s === 409, 'un médecin ne rejoint pas une officine', r);
r = await appel('POST', '/api/officine/personnel', { jeton: t1, json: { email: 'pas-un-email' } });
verifier(r.s === 400, 'email invalide → 400', r);
r = await appel('POST', '/api/officine/personnel', { jeton: t1, json: { email: `inconnu.${run}@test.cm`, role: 'titulaire' } });
verifier(r.s === 201 && r.d.utilisateurId === null && r.d.role === 'TITULAIRE', 'invitation d\'une adresse sans compte', r);
r = await appel('DELETE', `/api/officine/personnel/${r.d.id}`, { jeton: t1 });
verifier(r.s === 200, 'le titulaire annule une invitation', r);
r = await appel('DELETE', `/api/officine/personnel/${invitationPrep}`, { jeton: futur });
verifier(r.s === 404, 'le titulaire d\'une autre officine ne touche pas ce personnel (404)', r);
r = await appel('GET', '/api/officine/personnel', { jeton: t1 });
verifier(r.d.length === 2, 'personnel : fondateur + invitation en attente', r.d);

r = await appel('GET', '/api/invitations/me', { jeton: prep });
verifier(r.s === 200 && r.d.length === 1 && r.d[0].pharmacieId === ph1 && r.d[0].pharmacieNom, 'l\'invité voit son invitation', r.d);
r = await appel('GET', '/api/notifications/me', { jeton: prep });
verifier(JSON.stringify(r.d).includes('invité à rejoindre'), 'l\'invité est notifié', r.d);
r = await appel('POST', `/api/invitations/${invitationPrep}/accepter`, { jeton: patient });
verifier(r.s === 404, 'un autre compte n\'accepte pas cette invitation (404)', r);

// ---------- IDN-08 : contextes ----------
r = await appel('GET', '/api/auth/contextes', { jeton: prep });
verifier(r.s === 200 && r.d.length === 1 && r.d[0].role === 'patient', 'avant d\'accepter : seul le contexte patient', r.d);
r = await appel('POST', '/api/auth/contexte', { jeton: prep, json: { pharmacieId: ph1 } });
verifier(r.s === 404, 'pas de contexte officine sans appartenance (404)', r);
r = await appel('POST', `/api/invitations/${invitationPrep}/accepter`, { jeton: prep });
verifier(r.s === 200 && r.d.statut === 'ACTIF', 'l\'invité accepte', r);
r = await appel('POST', `/api/invitations/${invitationPrep}/accepter`, { jeton: prep });
verifier(r.s === 409, 'double acceptation → 409', r);
r = await appel('GET', '/api/notifications/me', { jeton: t1 });
verifier(JSON.stringify(r.d).includes('a rejoint le personnel'), 'le titulaire est notifié de l\'arrivée', r.d);
r = await appel('GET', '/api/auth/contextes', { jeton: prep });
verifier(r.d.length === 2 && r.d[0].actif && r.d[1].pharmacieId === ph1 && r.d[1].roleOfficine === 'preparateur' && !r.d[1].actif,
  'contextes : patient (actif) + officine 1 comme préparateur', r.d);
r = await appel('GET', '/api/officine/offres', { jeton: prep });
verifier(r.s === 403, 'tant que le contexte patient est actif, pas d\'accès à l\'officine', r);
r = await appel('POST', '/api/auth/contexte', { jeton: prep, json: { pharmacieId: ph1 } });
verifier(r.s === 200 && r.d.user.role === 'pharmacie' && r.d.user.pharmacieId === ph1 && r.d.user.roleOfficine === 'preparateur',
  'le préparateur passe dans le contexte de l\'officine', r);
r = await appel('GET', '/api/auth/me', { jeton: prep });
verifier(r.d.user?.role === 'pharmacie' && r.d.user.roleOfficine === 'preparateur', 'le contexte vaut pour les requêtes suivantes', r.d);

// Ce que le préparateur peut faire (D11) : offres, stock, profil en lecture.
r = await appel('GET', '/api/pharmacies/me', { jeton: prep });
verifier(r.s === 200 && r.d.id === ph1, 'préparateur : lit la fiche de l\'officine', r);
r = await appel('POST', '/api/officine/offres', { jeton: prep, json: { denomination: 'Paracétamol ' + run, dosage: '500 mg', formeGalenique: 'comprimé', prix: 500, quantiteInitiale: 10 } });
verifier(r.s === 201, 'préparateur : crée une offre avec son stock', r);
r = await appel('GET', '/api/officine/offres', { jeton: prep });
verifier(r.s === 200, 'préparateur : liste les offres', r);
// … et ce qui reste au titulaire.
r = await appel('PUT', '/api/pharmacies/me', { jeton: prep, json: { telephone: '690000000' } });
verifier(r.s === 403, 'préparateur : ne modifie pas la fiche', r);
r = await appel('GET', '/api/officine/personnel', { jeton: prep });
verifier(r.s === 403, 'préparateur : ne gère pas le personnel', r);
r = await appel('POST', '/api/officine/gardes', { jeton: prep, json: {} });
verifier(r.s === 403, 'préparateur : ne déclare pas de garde', r);
r = await appel('GET', '/api/prescriptions', { jeton: prep });
verifier(r.s === 403, 'préparateur : pas d\'accès aux ordonnances numériques', r);
r = await appel('GET', '/api/ordonnances', { jeton: prep });
verifier(r.s === 200 && Array.isArray(r.d) && r.d.length === 0, 'préparateur : aucune ordonnance papier', r);
r = await appel('POST', '/api/habilitations', { jeton: prep, form: demande('ONPC-prep-' + run) });
verifier(r.s === 403, 'préparateur : pas d\'habilitation de titulaire', r);
r = await appel('POST', '/api/reservations', { jeton: prep, json: { medicamentId: 1, pharmacieId: ph1, quantite: 1 } });
verifier(r.s === 403, 'dans le contexte officine, il ne réserve pas comme patient', r);

r = await appel('GET', '/api/officine/personnel', { jeton: t1 });
verifier(r.d.some(m => m.id === invitationPrep && m.statut === 'ACTIF' && m.nom), 'personnel : le préparateur est actif', r.d);
r = await appel('DELETE', `/api/officine/personnel/${invitationPrep}`, { jeton: t1 });
verifier(r.s === 200, 'le titulaire retire le préparateur', r);
r = await appel('GET', '/api/officine/offres', { jeton: prep });
verifier(r.s === 403, 'retrait immédiat : plus d\'accès dès la requête suivante', r);
r = await appel('GET', '/api/auth/me', { jeton: prep });
verifier(r.d.user?.role === 'patient' && r.d.user.pharmacieId === null, 'retiré, il retombe dans son contexte patient', r.d);
r = await appel('GET', '/api/notifications/me', { jeton: prep });
verifier(JSON.stringify(r.d).includes('ne faites plus partie'), 'le membre retiré est notifié', r.d);
r = await appel('DELETE', `/api/officine/personnel/${invitationPrep}`, { jeton: t1 });
verifier(r.s === 409, 'on ne retire pas deux fois', r);

// Co-titulaire : réinvité comme titulaire, il gère le personnel.
r = await appel('POST', '/api/officine/personnel', { jeton: t1, json: { email: `prep.${run}@test.cm`, role: 'TITULAIRE' } });
verifier(r.s === 201, 'après un retrait, nouvelle invitation possible (titulaire)', r);
const invitationCo = r.d.id;
r = await appel('POST', `/api/invitations/${invitationCo}/accepter`, { jeton: prep });
r = await appel('POST', '/api/auth/contexte', { jeton: prep, json: { pharmacieId: ph1 } });
verifier(r.s === 200 && r.d.user.roleOfficine === 'titulaire', 'co-titulaire dans le contexte de l\'officine', r);
r = await appel('GET', '/api/officine/personnel', { jeton: prep });
verifier(r.s === 200, 'le co-titulaire gère le personnel', r);
r = await appel('POST', '/api/auth/contexte', { jeton: prep, json: {} });
verifier(r.s === 200 && r.d.user.role === 'patient', 'retour au contexte patient', r);

// Le titulaire fondateur peut agir comme patient, puis revenir.
r = await appel('POST', '/api/auth/contexte', { jeton: t1, json: { pharmacieId: null } });
verifier(r.s === 200 && r.d.user.role === 'patient' && r.d.user.pharmacieId === null, 'le titulaire passe en contexte patient', r);
r = await appel('GET', '/api/patients/me', { jeton: t1 });
verifier(r.s === 200, 'en contexte patient, il a un profil patient', r);
r = await appel('GET', '/api/officine/offres', { jeton: t1 });
verifier(r.s === 403, 'en contexte patient, pas d\'accès à l\'officine', r);
r = await appel('POST', '/api/auth/contexte', { jeton: t1, json: { pharmacieId: ph2 } });
verifier(r.s === 404, 'contexte d\'une officine dont il n\'est pas membre → 404', r);
r = await appel('POST', '/api/auth/contexte', { jeton: t1, json: { pharmacieId: ph1 } });
verifier(r.s === 200 && r.d.user.role === 'pharmacie' && r.d.user.roleOfficine === 'titulaire', 'retour dans son officine', r);
r = await appel('GET', '/api/auth/contextes', { jeton: medecin });
verifier(r.s === 200 && r.d.length === 1 && r.d[0].role === 'medecin', 'un médecin n\'a qu\'un contexte', r.d);
r = await appel('POST', '/api/auth/contexte', { jeton: medecin, json: {} });
verifier(r.s === 403, 'un médecin ne change pas de contexte', r);

// ---------- IDN-02 : rafraîchissement et déconnexion ----------
r = await appel('POST', '/api/auth/login', { json: { email: `p.${run}@test.cm`, password: MDP } });
verifier(r.s === 200 && r.d.token && r.d.refreshToken, 'connexion : jeton d\'accès et jeton de rafraîchissement', r);
const rt1 = r.d.refreshToken;
r = await appel('POST', '/api/auth/refresh', { json: { refreshToken: rt1 } });
verifier(r.s === 200 && r.d.token && r.d.refreshToken && r.d.refreshToken !== rt1 && r.d.user?.id === patientId,
  'refresh : nouveaux jetons et profil', r);
const acces2 = r.d.token, rt2 = r.d.refreshToken;
r = await appel('GET', '/api/auth/me', { jeton: acces2 });
verifier(r.s === 200, 'le nouveau jeton d\'accès fonctionne', r);
r = await appel('POST', '/api/auth/refresh', { json: { refreshToken: rt1 } });
verifier(r.s === 401, 'un jeton de rafraîchissement déjà utilisé est refusé', r);
r = await appel('POST', '/api/auth/refresh', { json: {} });
verifier(r.s === 400, 'refresh sans jeton : 400', r);
r = await appel('GET', '/api/auth/me', { jeton: rt2 });
verifier(r.s === 401, 'un jeton de rafraîchissement ne sert pas de jeton d\'accès', r);
r = await appel('POST', '/api/auth/logout', { jeton: 'jeton.expire.invalide', json: { refreshToken: rt2 } });
verifier(r.s === 200 && r.d.success, 'déconnexion, même avec un jeton d\'accès invalide dans l\'en-tête', r);
r = await appel('POST', '/api/auth/refresh', { json: { refreshToken: rt2 } });
verifier(r.s === 401, 'après déconnexion, le jeton de rafraîchissement est révoqué', r);
r = await appel('POST', '/api/auth/logout', { json: { refreshToken: rt2 } });
verifier(r.s === 200, 'déconnexion répétée : toujours 200', r);
r = await appel('POST', '/api/auth/login', { jeton: 'jeton.expire.invalide', json: { email: `p.${run}@test.cm`, password: MDP } });
verifier(r.s === 200, 'connexion possible même avec un vieux jeton dans l\'en-tête', r);

console.log(`\n${ok} OK, ${ko} échec(s)`);
process.exit(ko ? 1 : 0);
