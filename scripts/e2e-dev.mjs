// Usage : node scripts/e2e-dev.mjs [http://localhost:8080]
// Backend lancé en mode développement (DEV_AUTH_ENABLED=true) avec ADMIN_EMAILS=admin.e2e@test.cm.
// Crée des comptes et des données de test : à lancer sur une base jetable, jamais en production.
// Scénario de bout en bout contre le backend porté (mode auth développement).
const B = process.argv[2] || 'http://localhost:18080';
const MDP = 'MotDePasse-e2e-123';
let ok = 0, ko = 0;

function verifier(cond, libelle, detail) {
  if (cond) { ok++; console.log('OK  ', libelle); }
  else { ko++; console.log('FAIL', libelle, detail === undefined ? '' : JSON.stringify(detail).slice(0, 400)); }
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

// 1. Inscriptions (admin d'abord : il doit exister pour être notifié)
const run = Date.now().toString(36);
await appel('POST', '/api/auth/register', { json: { role: 'patient', nom: 'Admin', email: 'admin.e2e@test.cm', password: MDP } });
let r = await appel('POST', '/api/auth/register', { json: { role: 'patient', nom: 'Patient', prenom: 'E2E', email: 'patient.'+run+'@test.cm', phone: '690000001', password: MDP } });
verifier(r.s === 200 && r.d.token && r.d.user?.role, 'inscription patient', r);
const patient = r.d.token;

r = await appel('POST', '/api/auth/register', { json: { role: 'patient', nom: 'Doublon', email: 'patient.'+run+'@test.cm', password: MDP } });
verifier(r.s === 400, 'email déjà utilisé refusé', r);

const f = new FormData();
Object.entries({ role: 'pharmacie', nom: 'Pharmacien', prenom: 'E2E', email: 'pharma.'+run+'@test.cm', phone: '690000002', password: MDP,
  pharmacyName: 'Pharmacie E2E ' + run, pharmacyPhone: '690000003', licence: 'LIC-E2E', rue: 'Rue 1', quartier: 'Bastos', ville: 'Yaoundé',
  latitude: '3.8880', longitude: '11.5160', horaires: '08h-20h' }).forEach(([k, v]) => f.append(k, v));
f.append('agrementMinsante', pdf(), 'agrement.pdf');
f.append('fichierRc', pdf(), 'rc.pdf');
r = await appel('POST', '/api/auth/register', { form: f });
verifier(r.s === 200 && r.d.pharmacy?.id, 'inscription pharmacien multipart', r);
const pharma = r.d.token, pharmacieId = r.d.pharmacy?.id;

r = await appel('POST', '/api/auth/login', { json: { email: 'admin.e2e@test.cm', password: MDP } });
verifier(r.s === 200 && r.d.user?.role?.toUpperCase() === 'ADMIN', 'admin promu via ADMIN_EMAILS', r);
const admin = r.d.token;

r = await appel('POST', '/api/auth/login', { json: { email: 'patient.'+run+'@test.cm', password: 'mauvais-mdp' } });
verifier(r.s === 401, 'mauvais mot de passe → 401', r);

r = await appel('GET', '/api/auth/me', { jeton: patient });
verifier(r.s === 200 && r.d.profilRequis === false, '/api/auth/me', r);

// 2. Validation de la pharmacie
r = await appel('GET', '/api/pharmacies/validated');
verifier(r.s === 200 && !r.d.some?.(p => p.id === pharmacieId), 'pharmacie en attente invisible du public', r);
r = await appel('GET', '/api/notifications/me', { jeton: admin });
verifier(r.s === 200 && JSON.stringify(r.d).includes('Pharmacie E2E ' + run), 'admin notifié de la nouvelle pharmacie', r);
r = await appel('GET', '/uploads/' + 'pharmacies/documents/x.pdf', { jeton: patient });
verifier(r.s === 403, 'documents légaux interdits au patient', r);
r = await appel('PATCH', `/api/pharmacies/${pharmacieId}/status`, { jeton: admin, json: { statut: 'VALIDEE' } });
verifier(r.s === 200 && r.d.pharmacy?.statut === 'active', 'admin valide la pharmacie', r);

// 3. Catalogue
r = await appel('POST', '/api/medicaments', { jeton: pharma, json: { denomination: 'Paracétamol', dosage: '500mg', formeGalenique: 'comprimé', categorie: 'Antalgique', prixUnitaire: 500 } });
verifier(r.s === 200 && r.d.id, 'ajout médicament', r);
const medId = r.d.id;
r = await appel('PUT', `/api/medicaments/${medId}/stock`, { jeton: pharma, json: { quantiteDisponible: 10, prixUnitaire: 450, seuilAlerte: 3 } });
verifier(r.s === 200 && r.d.stock === 10, 'mise à jour du stock', r);
r = await appel('POST', '/api/medicaments', { jeton: patient, json: { denomination: 'X', prixUnitaire: 1 } });
verifier(r.s === 403, 'patient ne crée pas de médicament', r);

// 4. Recherche
r = await appel('GET', '/api/pharmacies/search?q=' + encodeURIComponent('paracetamol 500') + '&lat=3.87&lon=11.52', { jeton: patient });
verifier(r.s === 200 && JSON.stringify(r.d).includes('Pharmacie E2E'), 'recherche d\'offres (sans accent, avec dosage)', r);
r = await appel('GET', '/api/medicaments/search-advanced?q=parac');
verifier(r.s === 200, 'suggestions', r);
r = await appel('GET', `/api/pharmacies/${pharmacieId}/details`);
verifier(r.s === 200 && JSON.stringify(r.d).includes('Paracétamol'), 'détails publics de la pharmacie', r);

// 5. Réservation
r = await appel('POST', '/api/reservations', { jeton: patient, json: { medicamentId: medId, pharmacieId, quantite: 2 } });
verifier(r.s === 200 && r.d.id, 'patient réserve', r);
const resId = r.d.id;
r = await appel('POST', '/api/reservations', { jeton: patient, json: { medicamentId: medId, pharmacieId, quantite: 50 } });
verifier(r.s === 400 || r.s === 409, 'réservation au-delà du stock refusée', r);
r = await appel('GET', '/api/reservations', { jeton: pharma });
verifier(r.s === 200 && r.d.some?.(x => x.id === resId), 'pharmacien voit la réservation', r);
r = await appel('PATCH', `/api/reservations/${resId}/statut`, { jeton: patient, json: { statut: 'VALIDE' } });
verifier(r.s === 403 || r.s === 409, 'patient ne peut pas valider', r);
r = await appel('PATCH', `/api/reservations/${resId}/statut`, { jeton: pharma, json: { statut: 'VALIDE' } });
verifier(r.s === 200, 'pharmacien valide la réservation', r);
r = await appel('GET', '/api/notifications/me/non-lues', { jeton: patient });
verifier(r.s === 200, 'notifications non lues du patient', r);
r = await appel('GET', '/api/notifications/me', { jeton: patient });
verifier(r.s === 200 && JSON.stringify(r.d).toLowerCase().includes('réserv'), 'patient notifié de la validation', r);

// 6. Ordonnance
const o = new FormData();
o.append('pharmacieId', String(pharmacieId));
o.append('commentaire', 'Test E2E');
o.append('fichier', pdf(), 'ordonnance.pdf');
r = await appel('POST', '/api/ordonnances', { jeton: patient, form: o });
verifier(r.s === 200 && r.d.id, 'envoi d\'ordonnance', r);
const ordId = r.d.id;
r = await appel('GET', `/api/ordonnances/${ordId}/fichier`, { jeton: pharma });
verifier(r.s === 200, 'pharmacie télécharge l\'ordonnance', r.s);
r = await appel('GET', `/api/ordonnances/${ordId}/fichier`, { jeton: admin });
verifier(r.s === 403 || r.s === 404, 'admin ne voit pas l\'ordonnance', r);
const faux = new FormData();
faux.append('pharmacieId', String(pharmacieId));
faux.append('fichier', new Blob(['MZ pas un pdf'], { type: 'application/pdf' }), 'virus.pdf');
r = await appel('POST', '/api/ordonnances', { jeton: patient, form: faux });
verifier(r.s === 400, 'faux PDF refusé', r);

// 7. Statistiques
r = await appel('GET', '/api/admin/stats', { jeton: admin });
verifier(r.s === 200, 'statistiques admin', r);
r = await appel('GET', '/api/admin/stats', { jeton: patient });
verifier(r.s === 403, 'statistiques interdites au patient', r);

console.log(`\n${ok} OK, ${ko} échec(s)`);
process.exit(ko ? 1 : 0);
