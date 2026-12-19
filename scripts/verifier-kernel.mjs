// Vérifie si le Kernel Yowyob accepte l'application configurée dans .env.
// Usage (depuis la racine du backend) : node scripts/verifier-kernel.mjs [adresse du Kernel]
// Lit KERNEL_CLIENT_ID, KERNEL_API_KEY, KERNEL_TENANT_ID et KERNEL_BASE_URL dans .env (même commentés par #).
// N'affiche jamais la clé. Compare la vraie clé à une clé inventée : si les réponses diffèrent, la clé est reconnue.
import { readFileSync } from 'node:fs';

function lireEnv(chemin) {
    let texte;
    try {
        texte = readFileSync(chemin, 'utf8');
    } catch {
        console.error(`Fichier ${chemin} introuvable : lancez le script depuis la racine du backend.`);
        process.exit(2);
    }
    // Une ligne active l'emporte ; une ligne commentée (# KERNEL_API_KEY=… en mode développement) sert de repli.
    const actives = {};
    const commentees = {};
    for (const ligne of texte.split(/\r?\n/)) {
        const m = ligne.match(/^\s*(#?)\s*([A-Z_]+)\s*=\s*(.*)$/);
        if (!m) continue;
        const cible = m[1] ? commentees : actives;
        if (!(m[2] in cible)) cible[m[2]] = m[3].trim().replace(/^["']|["']$/g, '');
    }
    const valeurs = { ...commentees, ...actives };
    // Un tenant vide actif veut dire « pas de tenant » : on n'utilise pas un ancien exemple commenté.
    if ('KERNEL_TENANT_ID' in actives) valeurs.KERNEL_TENANT_ID = actives.KERNEL_TENANT_ID;
    return valeurs;
}

const env = lireEnv('.env');
// Une adresse donnée en argument l'emporte : node scripts/verifier-kernel.mjs https://kernel-core-dev.yowyob.com
const base = (process.argv[2] || env.KERNEL_BASE_URL || 'https://kernel-core.yowyob.com').replace(/\/$/, '');
const clientId = env.KERNEL_CLIENT_ID || '';
const cle = env.KERNEL_API_KEY || '';
const tenant = env.KERNEL_TENANT_ID || '';

console.log(`Kernel      : ${base}`);
console.log(`Client ID   : ${clientId || '(vide)'}`);
console.log(`Clé API     : ${cle ? cle.length + ' caractères' : '(vide)'}`);
console.log(`Tenant ID   : ${tenant || '(vide : en-tête non envoyé)'}`);
if (!clientId || !cle) {
    console.log('\n❌ KERNEL_CLIENT_ID ou KERNEL_API_KEY manquant dans .env.');
    process.exit(1);
}

async function sonder(cleEssayee) {
    const entetes = { 'X-Client-Id': clientId, 'X-Api-Key': cleEssayee, Accept: 'application/json' };
    if (tenant) entetes['X-Tenant-Id'] = tenant;
    const resultats = {};
    for (const [nom, chemin, corps] of [
        ['application', '/api/client-applications/me', null],
        ['connexion', '/api/auth/login', { principal: 'verification.proxymedoc@example.com', password: 'MotDePasseInexistant1' }],
    ]) {
        try {
            const r = await fetch(base + chemin, {
                method: corps ? 'POST' : 'GET',
                headers: corps ? { ...entetes, 'Content-Type': 'application/json' } : entetes,
                body: corps ? JSON.stringify(corps) : undefined,
            });
            const texte = (await r.text()).slice(0, 200);
            resultats[nom] = { statut: r.status, message: texte };
        } catch (e) {
            resultats[nom] = { statut: 'erreur réseau', message: e.message };
        }
    }
    return resultats;
}

const vraie = await sonder(cle);
const fausse = await sonder('cle-inventee-' + 'x'.repeat(30));

console.log('\n                 vraie clé   clé inventée');
for (const nom of ['application', 'connexion']) {
    console.log(`${nom.padEnd(16)} ${String(vraie[nom].statut).padEnd(11)} ${fausse[nom].statut}`);
}

const identique = ['application', 'connexion'].every(
    (n) => vraie[n].statut === fausse[n].statut && vraie[n].message === fausse[n].message);

if (typeof vraie.application.statut !== 'number') {
    console.log('\n⚠️  Kernel injoignable : vérifiez votre connexion Internet.');
    process.exit(1);
} else if (identique) {
    console.log('\n⏳ Le Kernel répond pareil à la vraie clé et à une clé inventée :');
    console.log('   l\'application n\'est pas encore reconnue (pas activée, ou tenant manquant).');
    process.exit(1);
} else {
    console.log('\n✅ Le Kernel distingue votre clé d\'une clé inventée : l\'application est reconnue.');
    console.log(`   Réponse « application » : ${vraie.application.message || '(vide)'}`);
    console.log(`   Réponse « connexion »   : ${vraie.connexion.message || '(vide)'}`);
    console.log('   (Un refus de connexion est normal : le compte de test n\'existe pas.)');
}
