# API ProxyMédoc : routes du backend

Référence pour les développeurs du frontend. Elle décrit chaque route : qui peut l'appeler, ce
qu'elle attend et ce qu'elle renvoie. La documentation interactive (générée depuis le code) est
disponible sur `http://localhost:8080/swagger-ui.html` quand le backend tourne.

Le document a deux parties :

- **Partie 1 (sections 1 à 9)** : les routes **disponibles aujourd'hui**. C'est ce que le frontend
  peut appeler maintenant.
- **Partie 2 (sections 10 à 17)** : les routes **prévues** pour la v1, classées par bloc de
  fonctionnalités, avec leur état (existe, à modifier, nouvelle) et la correspondance entre les
  routes actuelles et celles qui les remplacent.

# Partie 1 : routes disponibles aujourd'hui

## Généralités

**URL de base** : `http://localhost:8080` en local. Toutes les routes commencent par `/api`, sauf
les fichiers envoyés (`/uploads/...`).

**Authentification** : envoyer le jeton reçu à la connexion dans l'en-tête

```
Authorization: Bearer <token>
```

**Rôles** : `patient`, `pharmacie` (le pharmacien), `medecin` (prescripteur), `admin`. Dans les tableaux ci-dessous :

| Accès | Signification |
|---|---|
| Public | Sans jeton |
| Connecté | Tout jeton valide, quel que soit le rôle |
| Patient / Pharmacie / Admin | Jeton d'un compte ayant ce rôle |

Quand une route est « Connecté », le backend filtre selon l'appelant : chacun ne voit que ses
propres données. On ne passe jamais l'identifiant de l'utilisateur dans la requête : il est lu
dans le jeton.

**Corps des requêtes** : JSON (`Content-Type: application/json`), sauf les routes marquées
*multipart* (`multipart/form-data`, pour l'envoi de fichiers).

**Fichiers acceptés** : PDF, JPG, PNG, WEBP. 10 Mo maximum par fichier. Le contenu réel est vérifié
(un fichier renommé en `.pdf` est refusé, 415). **Ordonnances papier** : PDF, JPG ou PNG seulement,
**5 Mo** maximum ; les métadonnées des photos (EXIF, position GPS…) sont retirées au stockage.

**Montants** : en francs CFA (XAF), **nombres entiers**. Un prix décimal (`1500.5`) est refusé (400).

**Fichiers envoyés** : les URL renvoyées (`photo1Url`, `imageUrl`, `noticeUrl`...) sont relatives,
par exemple `/uploads/pharmacies/images/abc.jpg`. Les préfixer par l'URL de base.

### Format des erreurs

Toutes les erreurs ont la même forme :

```json
{
  "success": false,
  "status": 400,
  "code": "REQUETE_INVALIDE",
  "message": "La quantité doit être au moins 1",
  "errors": { "quantite": "La quantité doit être au moins 1" },
  "timestamp": "2026-12-11T21:14:02.851Z"
}
```

`errors` n'apparaît que pour les erreurs de validation des champs (un message par champ).
`message` est en français et peut être affiché tel quel à l'utilisateur. `code` est stable et sert
au programme (ne pas tester le texte de `message`) :

| `code` | Statut | Que faire |
|---|---|---|
| `REQUETE_INVALIDE` | 400 | Corriger la saisie |
| `NON_AUTHENTIFIE` | 401 | Se (re)connecter |
| `IDENTIFIANTS_INVALIDES` | 401 | Mauvais email ou mot de passe |
| `ACCES_REFUSE` | 403 | Rôle insuffisant |
| `INTROUVABLE` | 404 | N'existe pas ou n'est pas visible par l'appelant |
| `CONFLIT_VERSION` | 409 | L'objet a changé entre-temps : **relire puis réessayer** |
| `TRANSITION_INTERDITE` | 409 | Action impossible dans l'état actuel : **ne pas réessayer** |
| `CONFLIT_DONNEES` | 409 | Doublon ou ressource encore utilisée |
| `FICHIER_TROP_GROS` | 413 | Réduire le fichier |
| `TYPE_FICHIER_REFUSE` | 415 | Changer de format |
| `SERVICE_INDISPONIBLE` | 503 | Réessayer plus tard |

| Code | Cas |
|---|---|
| 400 | Données invalides, règle métier non respectée |
| 401 | Pas de jeton, jeton expiré ou invalide, mauvais identifiants |
| 403 | Rôle insuffisant, ou ressource d'un autre utilisateur |
| 404 | Introuvable (ou invisible pour l'appelant) |
| 409 | Changement de statut interdit, ou objet modifié entre-temps (voir `code`) |
| 413 | Fichier trop volumineux |
| 415 | Type de fichier refusé, ou contenu qui ne correspond pas à l'extension |
| 503 | Service externe indisponible (service d'identité) |

---

## 1. Authentification `/api/auth`

| Méthode | Route | Accès | Rôle |
|---|---|---|---|
| POST | `/api/auth/login` | Public | Connexion |
| POST | `/api/auth/register` | Public | Inscription patient ou pharmacien |
| POST | `/api/auth/refresh` | Public | Nouveaux jetons à partir du `refreshToken` |
| POST | `/api/auth/logout` | Public | Déconnexion (révoque le `refreshToken`) |
| GET | `/api/auth/me` | Connecté | Profil de l'utilisateur connecté |

### POST `/api/auth/login`

```json
{ "email": "patient@test.cm", "password": "MotDePasse123" }
```

Réponse 200 :

```json
{
  "success": true,
  "message": "Connexion réussie",
  "token": "eyJhbGciOi...",
  "refreshToken": "dGhpcy1pcy1vcGFxdWU...",
  "type": "Bearer",
  "user": { "id": 1, "role": "patient", "name": "E2E Patient", "email": "patient@test.cm" },
  "profilRequis": false
}
```

> **Nouveau** : avec le Kernel Yowyob, un compte peut exister sans profil ProxyMédoc (compte créé
> sur une autre application Yowyob). Dans ce cas `user` vaut `null` et `profilRequis` vaut `true` :
> rediriger vers le formulaire d'inscription, puis appeler `POST /api/auth/register` **avec le
> jeton** reçu (le compte n'est pas recréé, seul le profil l'est).

Erreurs : 400 si un champ manque, 401 si les identifiants sont faux.

### POST `/api/auth/refresh` (IDN-02)

```json
{ "refreshToken": "dGhpcy1pcy1vcGFxdWU..." }
```

Réponse 200 : même format que la connexion (`token`, `refreshToken`, `user`, `profilRequis`). Le
`refreshToken` **peut changer** : toujours garder celui de la dernière réponse (en mode
développement, chaque jeton ne sert qu'une fois). 401 si le jeton est inconnu, expiré ou révoqué :
renvoyer vers la page de connexion. Relayé vers `POST /api/auth/refresh` du Kernel.

### POST `/api/auth/logout` (IDN-02)

```json
{ "refreshToken": "dGhpcy1pcy1vcGFxdWU..." }
```

En-tête `Authorization: Bearer <token>` facultatif (relayé au Kernel). Réponse 200
`{ "success": true, "message": "Déconnexion réussie" }`, **même si les jetons sont déjà
invalides** : le frontend efface ses jetons dans tous les cas. Le `refreshToken` est révoqué ; le
jeton d'accès, de courte durée, expire de lui-même. Un jeton d'accès expiré dans l'en-tête ne
bloque ni `/login`, ni `/refresh`, ni `/logout`.

### POST `/api/auth/register`

Deux formats acceptés.

**JSON** (patient, ou pharmacien sans documents) :

```json
{
  "role": "patient",
  "nom": "Mbarga",
  "prenom": "Paul",
  "email": "paul@test.cm",
  "phone": "690000000",
  "password": "MotDePasse123"
}
```

**Multipart** (pharmacien avec documents) : mêmes champs texte, plus les fichiers.

| Champ | Obligatoire | Description |
|---|---|---|
| `role` | non | `patient` (défaut), `pharmacie` ou `medecin` |
| `nom` (ou `name`) | oui | Nom |
| `prenom` | non | Prénom |
| `email` | oui | Adresse e-mail (unique) |
| `phone` | non | Téléphone |
| `password` | oui* | 8 caractères minimum (*inutile si on envoie un jeton, voir `profilRequis`) |
| `pharmacyName` | pharmacie | Nom de la pharmacie |
| `pharmacyPhone` | non | Téléphone de la pharmacie |
| `licence` | non | Numéro de licence |
| `rue`, `quartier`, `ville`, `pointRepere`, `adresse` | non | Adresse |
| `latitude`, `longitude` | non | Position ; doit être au Cameroun |
| `horaires` | non | Ex. `Lun-Sam: 08h-20h` |
| `estDeGarde` | non | `true` / `false` |
| `contact` | non | Contact libre |
| `agrementMinsante` | non | Fichier : agrément du ministère de la Santé |
| `fichierRc` | non | Fichier : registre de commerce |
| `pharmacyImages` | non | Fichiers : jusqu'à 3 photos (champ répété) |

Réponse 200 : même forme que la connexion, plus pour un pharmacien :

```json
"pharmacy": { "id": 5, "photo1Url": "/uploads/...", "photo2Url": null, "photo3Url": null }
```

La pharmacie est créée **en attente** : elle n'apparaît pour les patients qu'après validation par
un admin. Les admins reçoivent une notification.

Le rôle `admin` ne peut pas être demandé : les comptes admin sont les adresses configurées côté
serveur (`ADMIN_EMAILS`).

Erreurs : 400 (`Email déjà utilisé`, `Rôle invalide`, `La pharmacie doit être située au Cameroun`,
mot de passe trop court...).

### Vérification du contact (IDN-01)

Avec le Kernel, l'inscription envoie un **lien de vérification par email** ; tant que l'email n'est
pas vérifié, `POST /api/auth/login` répond **403 `EMAIL_NON_VERIFIE`**. Le téléphone se vérifie par
un **code OTP reçu par SMS**. Les deux routes sont publiques (le jeton d'accès, s'il existe, est
relayé au Kernel).

`POST /api/auth/verify/renvoyer` — (re)envoyer la vérification :

```json
{ "canal": "email", "email": "patient@test.cm" }
{ "canal": "telephone", "telephone": "+237690000001" }
```

Réponse 200 : `{ "success": true, "canal": "telephone", "message": "...", "defi": "…", "expireDansSecondes": 300 }`.
`defi` n'existe que pour le téléphone : le garder pour la confirmation. En mode développement
seulement (sans Kernel), la réponse contient aussi `codeDev` (le code ou le jeton du lien), puisqu'aucun
SMS ni email n'est envoyé.

**Limite des envois** (la route est publique et chaque SMS est facturé ; le Kernel ne documente aucun
quota) : vérifiée **avant** l'appel au Kernel, sur une heure glissante, compteurs en mémoire (par
instance, remis à zéro au redémarrage). Par défaut :

- par destinataire (téléphone réduit à ses chiffres, indicatif 237 ajouté aux numéros à 9 chiffres ;
  email en minuscules) : **60 s** au moins entre deux envois et **5** envois par heure ;
- par adresse IP : **10** par heure ;
- par compte connecté (jeton fourni) : **10** par heure.

Au-delà : **429 `TROP_DE_DEMANDES`**, en-tête `Retry-After` (secondes) et
`errors.reessayerDansSecondes`. Un envoi refusé ne compte pas. Réglages :
`app.verification.renvoi.*` (variables `RENVOI_DELAI_MIN_SECONDES`, `RENVOI_MAX_PAR_DESTINATAIRE`,
`RENVOI_MAX_PAR_IP`, `RENVOI_MAX_PAR_COMPTE`). L'IP est celle de la connexion ; derrière Traefik
(`RENVOI_PROXY_DE_CONFIANCE=true`, posé dans `docker-compose.prod.yml`), c'est la dernière entrée de
`X-Forwarded-For`, écrite par le proxy.

`POST /api/auth/verify` — confirmer :

```json
{ "canal": "email", "token": "<jeton du lien reçu par email>" }
{ "canal": "telephone", "defi": "…", "code": "123456" }
```

Réponse 200 : `{ "success": true, "canal": "...", "message": "Email vérifié" }`. 400 si le canal est
inconnu, si un champ manque, ou si le code ou le lien est faux, expiré ou déjà utilisé (message du
Kernel). Relayé vers `/api/auth/email-verification/*` et `/api/auth/phone-verification/*` du Kernel.

### GET `/api/auth/me`

```json
{
  "success": true,
  "user": { "id": 1, "role": "patient", "name": "E2E Patient", "email": "patient@test.cm" },
  "profilRequis": false,
  "email": "patient@test.cm"
}
```

---

## 2. Pharmacies `/api/pharmacies`

| Méthode | Route | Accès | Rôle |
|---|---|---|---|
| GET | `/api/pharmacies` | Public | Liste (admin : toutes ; autres : validées) |
| GET | `/api/pharmacies/validated` | Public | Pharmacies validées |
| GET | `/api/pharmacies/with-stocks` | Public | Pharmacies validées avec leur catalogue |
| GET | `/api/pharmacies/{id}` | Public | Fiche d'une pharmacie |
| GET | `/api/pharmacies/{id}/details` | Public | Fiche avec catalogue |
| GET | `/api/pharmacies/{id}/itineraire?lat=&lon=` | Public | Itinéraire depuis une position |
| GET | `/api/pharmacies/search?q=&lat=&lon=` | Public | Recherche d'un médicament dans les pharmacies |
| PATCH | `/api/pharmacies/{id}/status` | Admin | Valider, suspendre, rejeter |
| GET | `/api/pharmacies/me` | Pharmacie | Ma pharmacie (avec catalogue) |
| PUT | `/api/pharmacies/me` | Pharmacie | Modifier ma pharmacie |
| PUT | `/api/pharmacies/me/photos` | Pharmacie | Photos (*multipart*) |

Une pharmacie non validée n'est visible que par son pharmacien et par l'admin (404 pour les autres).

### Fiche pharmacie (`/api/pharmacies`, `/validated`, `/{id}`)

```json
{
  "id": 1,
  "nom": "Pharmacie du Palais",
  "adresse": "Etoudi, Yaoundé",
  "latitude": 3.9137422,
  "longitude": 11.5255433,
  "telephone": "+237 2 22 21 22 58",
  "statut": "VALIDEE",
  "horaires": "Lun-Sam: 08h-21h, Dim: Fermé",
  "estDeGarde": true,
  "numeroLicence": null,
  "scoreIa": null,
  "contact": null,
  "photo1Url": null, "photo2Url": null, "photo3Url": null,
  "fichierRc": null,
  "agrementMinsante": null
}
```

`statut` : `EN_ATTENTE`, `VALIDEE`, `SUSPENDUE`, `REJETEE`. `fichierRc` et `agrementMinsante` ne
sont remplis que pour l'admin.

### Pharmacie avec catalogue (`/with-stocks`, `/{id}/details`, `/me`)

Format historique, différent de la fiche ci-dessus (noms de champs conservés pour le frontend
existant) :

```json
{
  "id": 1,
  "nom": "Pharmacie du Palais",
  "adresse": "Etoudi, Yaoundé",
  "rue": null, "quartier": null, "ville": "Yaoundé", "pointRepere": null,
  "adresseComplete": "Etoudi, Yaoundé",
  "telephone": "+237 2 22 21 22 58",
  "horaires": "Lun-Sam: 08h-21h, Dim: Fermé",
  "garde": true,
  "statut": "active",
  "score_ia": 0,
  "latitude": 3.9137422,
  "longitude": 11.5255433,
  "contact": null,
  "licence": null,
  "photo1Url": null, "photo2Url": null, "photo3Url": null,
  "images": [],
  "meds": [ { "...": "voir « Médicament vendu » ci-dessous" } ]
}
```

Ici `statut` vaut `active`, `attente`, `suspendue` ou `rejetee`.

**Médicament vendu** (élément de `meds`) :

```json
{
  "id": 3,
  "nom": "Paracétamol",
  "denomination": "Paracétamol",
  "prix": 250,
  "indicateur": "DISPONIBLE",
  "dateMaj": "2026-12-17",
  "dispo": true,
  "description": "Analgesique courant.",
  "image": null, "imageUrl": null, "noticeUrl": null,
  "categorie": "analgesique",
  "formeGalenique": "comprime",
  "dosage": "500mg",
  "exigeOrdonnance": false
}
```

**Stock indicatif (STK-04)** : le public ne voit jamais la quantité exacte, seulement `indicateur`
(`DISPONIBLE`, `STOCK_FAIBLE` quand le disponible est au plus égal au seuil d'alerte, `RUPTURE`) et
`dateMaj`. Seule l'officine elle-même (`/api/pharmacies/me`) reçoit en plus `stock` (physique),
`bloque`, `disponible` et `seuilAlerte`. ⚠️ Le champ `stock` a disparu des réponses publiques
(`/with-stocks`, `/{id}/details`, recherche) : le frontend doit utiliser `indicateur`.

### GET `/api/pharmacies/search?q=paracetamol 500&lat=3.87&lon=11.52`

Recherche d'un médicament dans toutes les pharmacies validées qui l'ont en stock. Insensible aux
accents et à la casse ; un dosage dans `q` (`500`, `500mg`) est pris en compte. `lat` et `lon`
sont facultatifs. Sans position, ou avec une position hors du Cameroun, pas de classement par
distance. Sans `q`, la réponse est une liste vide.

Réponse : liste d'offres, la meilleure en premier (dosage exact, puis 50 % distance / 50 % prix).

```json
[
  {
    "pharmacieId": 1,
    "pharmacieNom": "Pharmacie du Palais",
    "adresse": "Etoudi, Yaoundé",
    "adresseComplete": "Etoudi, Yaoundé",
    "pointRepere": null,
    "telephone": "+237 2 22 21 22 58",
    "horaires": "Lun-Sam: 08h-21h, Dim: Fermé",
    "garde": true,
    "statut": "active",
    "score_ia": 0,
    "latitude": 3.9137422,
    "longitude": 11.5255433,
    "images": [],
    "distance": 4.9,
    "distanceSource": "haversine",
    "dosageMatch": true,
    "prix": 250,
    "score": 0.35,
    "med": { "...": "Médicament vendu" }
  }
]
```

`distance` est en kilomètres. `distanceSource` : `ors` (distance par la route), `haversine` (à vol
d'oiseau) ou `none` (pas de position : `distance` vaut alors 0). `score` va de 0 à 1 : **plus il
est bas, meilleure est l'offre**. `dosageMatch` indique que le dosage demandé correspond.

### GET `/api/pharmacies/{id}/itineraire?lat=3.87&lon=11.52`

```json
{ "geometry": [[3.87, 11.52], [3.871, 11.523], [3.9137, 11.5255]], "distanceKm": 4.2, "durationMin": 11, "source": "ors" }
```

`geometry` est une liste de points `[latitude, longitude]` à tracer sur la carte. Si le calcul
d'itinéraire est indisponible (pas de clé OpenRouteService côté serveur, quota, réseau),
`source` vaut `fallback` : `geometry` contient seulement le départ et l'arrivée (ligne droite),
et `distanceKm` / `durationMin` valent `null`.

Erreurs : 400 si la position est hors du Cameroun, 404 si la position de la pharmacie est inconnue.

### PATCH `/api/pharmacies/{id}/status` (admin)

```json
{ "statut": "VALIDEE", "motif": "Documents conformes" }
```

`statut` : `VALIDEE`, `SUSPENDUE` ou `REJETEE`, selon les règles d'agrément du bloc 1 (PHA-02,
section 10 : transition interdite → 409). `motif` facultatif ici (255 caractères max), obligatoire
sur les nouvelles routes `/api/admin/pharmacies/{id}/...`. La pharmacie est notifiée.

Réponse : `{ "success": true, "message": "Statut mis à jour", "pharmacy": { pharmacie avec catalogue } }`

### PUT `/api/pharmacies/me` (pharmacien)

Tous les champs sont facultatifs : absent ou `null` = inchangé, texte vide = effacé.

```json
{
  "nom": "Pharmacie du Palais",
  "rue": "Rue 1", "quartier": "Etoudi", "ville": "Yaoundé", "pointRepere": "Face au marché",
  "adresse": "...",
  "telephone": "...", "contact": "...", "numeroLicence": "...",
  "horaires": "Lun-Sam: 08h-21h",
  "latitude": 3.91, "longitude": 11.52,
  "estDeGarde": true
}
```

Réponse : `{ "success": true, "message": "...", "pharmacy": { pharmacie avec catalogue } }`

### PUT `/api/pharmacies/me/photos` (pharmacien, *multipart*)

| Champ | Description |
|---|---|
| `photo1`, `photo2`, `photo3` | Fichier : remplace la photo de cet emplacement |
| `supprimer` | Numéro d'emplacement à vider (`1`, `2` ou `3`), champ répétable |

Réponse : même forme que `PUT /api/pharmacies/me`.

---

## 3. Médicaments et stock `/api/medicaments`

Chaque pharmacie a son propre catalogue : un médicament appartient à une seule pharmacie, avec son
prix et son stock.

| Méthode | Route | Accès | Rôle |
|---|---|---|---|
| GET | `/api/medicaments` | Public | Tous les médicaments, ou `?pharmacieId=` |
| GET | `/api/medicaments/{id}` | Public | Fiche d'un médicament |
| GET | `/api/medicaments/search-advanced?q=` | Public | Suggestions pendant la saisie |
| POST | `/api/medicaments` | Pharmacie | Ajouter à mon catalogue |
| POST | `/api/medicaments/with-files` | Pharmacie | Ajouter avec photo et notice (*multipart*) |
| PUT | `/api/medicaments/{id}` | Pharmacie, Admin | Modifier la fiche |
| PUT | `/api/medicaments/{id}/stock` | Pharmacie | Stock, prix, seuil d'alerte |
| DELETE | `/api/medicaments/{id}/stock` | Pharmacie | Retirer de mon catalogue |

Un pharmacien ne peut modifier que les médicaments de sa pharmacie (403 sinon).

### Fiche médicament (GET, POST, PUT)

```json
{
  "id": 3,
  "denomination": "Paracétamol",
  "categorie": "analgesique",
  "description": "Analgesique courant.",
  "prixUnitaire": null,
  "formeGalenique": "comprime",
  "dosage": "500mg",
  "exigeOrdonnance": false,
  "imageUrl": null,
  "noticeUrl": null,
  "pharmacieId": 1,
  "pharmacieNom": "Pharmacie du Palais"
}
```

Le prix et le stock sont dans le catalogue de la pharmacie (`/api/pharmacies/{id}/details`).

### POST `/api/medicaments` et PUT `/api/medicaments/{id}`

```json
{
  "denomination": "Paracétamol",
  "prixUnitaire": 500,
  "categorie": "analgesique",
  "description": "...",
  "formeGalenique": "comprimé",
  "dosage": "500mg",
  "exigeOrdonnance": false,
  "imageUrl": null,
  "noticeUrl": null
}
```

`denomination` et `prixUnitaire` (entier XAF ≥ 0) sont obligatoires. La création ajoute le médicament au
catalogue de la pharmacie du pharmacien connecté, à ce prix, avec un stock de 0.

### POST `/api/medicaments/with-files` (*multipart*)

Champs texte : `denomination`, `categorie`, `description`, `formeGalenique`, `dosage`,
`exigeOrdonnance` (`true`/`false`), `prixUnitaire`, `stock`. Fichiers : `photo`, `notice`.

### PUT `/api/medicaments/{id}/stock`

```json
{ "quantiteDisponible": 10, "prixUnitaire": 450, "seuilAlerte": 3 }
```

Champs facultatifs (absent = inchangé), valeurs positives. `seuilAlerte` est enregistré mais ne
déclenche pas encore de notification.

Réponse : `{ "success": true, "stock": 10 }`

### DELETE `/api/medicaments/{id}/stock`

Réponse 204, sans corps. La fiche est conservée si des réservations y font référence (historique).

### GET `/api/medicaments/search-advanced?q=parac`

```json
[ { "id": 3, "denomination": "Paracétamol", "categorie": "analgesique", "dosage": "500mg", "formeGalenique": "comprime" } ]
```

400 si `q` est vide.

---

## 4. Réservations `/api/reservations`

| Méthode | Route | Accès | Rôle |
|---|---|---|---|
| GET | `/api/reservations` | Connecté | Patient : les siennes ; pharmacien : celles de sa pharmacie ; admin : toutes |
| POST | `/api/reservations` | Patient | Réserver |
| PATCH | `/api/reservations/{id}/statut` | Connecté | Valider, refuser, annuler |

### POST `/api/reservations`

```json
{ "medicamentId": 3, "pharmacieId": 1, "quantite": 2, "dateExpiration": "2026-12-20" }
```

| Champ | Règle |
|---|---|
| `medicamentId`, `pharmacieId` | Obligatoires |
| `quantite` | 1 à 100, et pas plus que le stock disponible |
| `dateExpiration` | Facultative : défaut dans 7 jours, 30 jours maximum |

La pharmacie est notifiée.

### Réservation (réponse)

```json
{
  "id": 7,
  "patientId": 1,
  "medicamentId": 3,
  "pharmacieId": 1,
  "quantite": 2,
  "dateReservation": "2026-12-11",
  "dateExpiration": "2026-12-18",
  "statut": "EN_ATTENTE",
  "motifRefus": null,
  "medicamentNom": "Paracétamol",
  "pharmacieNom": "Pharmacie du Palais",
  "patientNom": "E2E Patient"
}
```

### PATCH `/api/reservations/{id}/statut`

```json
{ "statut": "REFUSEE", "motif": "Rupture de stock" }
```

| Statut demandé | Qui | Depuis |
|---|---|---|
| `VALIDE` | Pharmacie concernée | `EN_ATTENTE` |
| `REFUSEE` (motif obligatoire) | Pharmacie concernée | `EN_ATTENTE` |
| `RETIREE` | Pharmacie concernée | `VALIDE` |
| `ANNULEE` | Patient | `EN_ATTENTE` ou `VALIDE` |

**Stock :** à la création, la quantité est bloquée sur le stock de la pharmacie (elle n'est plus
proposée aux autres patients). `REFUSEE`, `ANNULEE` et `EXPIREE` libèrent ces unités ; `RETIREE`
(retrait au comptoir) les sort du stock physique. Le pharmacien n'a donc pas à corriger la quantité
à la main après un retrait.

`EXPIREE` est posé automatiquement (au démarrage puis chaque nuit à 1 h) quand la date
d'expiration est dépassée ; le patient est notifié.
Transition interdite : 409. Mauvais acteur : 403. L'autre partie est notifiée.

---

## 5. Ordonnances papier `/api/ordonnances-papier` (anciennement `/api/ordonnances`)

Les nouvelles routes (`/api/ordonnances-papier`, bloc 3 : PAP-01 à PAP-03) et les anciennes
(`/api/ordonnances`) répondent toutes les deux, avec les mêmes formats, tant que le frontend n'est pas
passé aux nouvelles.

| Méthode | Route | Accès | Rôle |
|---|---|---|---|
| POST | `/api/ordonnances-papier` | Patient | Envoyer une ordonnance à une pharmacie (*multipart*) |
| GET | `/api/ordonnances-papier` | Connecté | Patient : les siennes ; pharmacien : celles reçues |
| GET | `/api/ordonnances-papier/{id}` | Connecté | Une ordonnance |
| GET | `/api/ordonnances-papier/{id}/fichier` | Connecté | Télécharger le fichier |
| POST | `/api/ordonnances-papier/{id}/verification` | Pharmacie destinataire | Conforme / non conforme / non vérifiable |
| POST | `/api/ordonnances-papier/{id}/transcription` | Pharmacie destinataire | Saisir les lignes (ordonnance numérisée) |
| PATCH | `/api/ordonnances-papier/{id}/statut` | Connecté | Traiter ou annuler |

Seuls le patient et la pharmacie destinataire y ont accès. L'admin n'y a pas accès (données
médicales). Les fichiers d'ordonnance ne sont jamais servis par `/uploads`.

### POST `/api/ordonnances` (*multipart*)

| Champ | Description |
|---|---|
| `pharmacieId` | Pharmacie destinataire (validée) |
| `fichier` | PDF, JPG ou PNG, 5 Mo max (413 si trop gros, 415 si autre format) |

L'empreinte SHA-256 du fichier est enregistrée : si le même fichier a déjà été déposé, la réponse
indique `"doublonSuspect": true` (le dépôt n'est pas bloqué ; c'est une alerte pour le pharmacien).

### Ordonnance (réponse)

```json
{
  "id": 4,
  "dateEnvoi": "2026-12-11T22:14:03",
  "statut": "EN_ATTENTE",
  "commentairePharmacie": null,
  "fichierDisponible": true,
  "patientId": 1,
  "patientNom": "E2E Patient",
  "pharmacieId": 1,
  "pharmacieNom": "Pharmacie du Palais",
  "doublonSuspect": false,
  "resultatVerification": null,
  "motifVerification": null,
  "dateVerification": null,
  "prescriptionId": null
}
```

`prescriptionId` : identifiant de la transcription (PAP-03), à lire avec `GET /api/prescriptions/{id}`,
ou `null` si l'ordonnance n'a pas été transcrite.

### POST `/api/ordonnances-papier/{id}/verification` (pharmacie destinataire)

```json
{ "resultat": "NON_CONFORME", "motif": "Cachet illisible" }
```

`resultat` : `CONFORME`, `NON_CONFORME` (motif obligatoire) ou `NON_VERIFIABLE`. Impossible sur une
ordonnance annulée ou déjà transcrite (409). Réponse : l'ordonnance, avec `doublonSuspect` pour attirer l'attention.

### POST `/api/ordonnances-papier/{id}/transcription` (pharmacie destinataire)

```json
{ "lignes": [ { "referentielId": 1, "posologie": "1 cp matin et soir", "duree": "7 jours",
                "quantite": 2, "unite": "boîte" } ] }
```

Mêmes lignes que pour une ordonnance numérique (voir section 12). Exige une vérification `CONFORME`
au préalable (sinon 409). Une ordonnance papier ne se transcrit qu'une fois (409).

Réponse **201** : une ordonnance numérique d'origine `NUMERISEE` (format de la section 12), émise
d'emblée, avec un code `NUM-AAAA-NNNNNN`, sans médecin ni empreinte, la mention « Transcription
d'une ordonnance papier, non signée », et déjà transmise à l'officine qui l'a saisie. Elle sert
ensuite à réserver et à délivrer comme une ordonnance électronique ; le patient la voit et peut la
transférer à une autre officine.

### GET `/api/ordonnances/{id}/fichier`

Renvoie le fichier lui-même (`application/pdf`, `image/jpeg`...), pas du JSON. Avec `fetch`, lire
la réponse en `blob()` puis l'ouvrir avec `URL.createObjectURL`.

### PATCH `/api/ordonnances/{id}/statut`

```json
{ "statut": "VALIDEE", "motif": "Disponible demain matin" }
```

| Statut demandé | Qui | Depuis |
|---|---|---|
| `VALIDEE` | Pharmacie | `EN_ATTENTE` |
| `REFUSEE` (motif obligatoire) | Pharmacie | `EN_ATTENTE` |
| `PRETE` | Pharmacie | `VALIDEE` |
| `ANNULEE` | Patient | `EN_ATTENTE` ou `VALIDEE` |

`motif` devient `commentairePharmacie`. L'autre partie est notifiée.

---

## 6. Notifications `/api/notifications`

Détail et règles : section 14 (bloc 5).

| Méthode | Route | Accès | Rôle |
|---|---|---|---|
| GET | `/api/notifications/me?nonLues=&page=&taille=` | Connecté | Page de notifications, les plus récentes d'abord |
| GET | `/api/notifications/me/non-lues` | Connecté | Nombre de non lues : `{ "count": 3 }` |
| PATCH | `/api/notifications/{id}/lue` | Connecté | Marquer lue : `{ "success": true }` (aussi si déjà lue ; 404 si elle n'est pas à vous) |
| PATCH | `/api/notifications/me/lues` | Connecté | Tout marquer lu : `{ "success": true, "count": 3 }` |
| GET | `/api/notifications/flux` | Connecté | Temps réel (SSE) |

```json
{
  "contenu": [
    {
      "id": 12,
      "message": "Votre réservation n°42 est acceptée (à retirer avant le 15/01/2027).",
      "type": "RESERVATION",
      "dateEnvoi": "2026-12-11T22:14:03",
      "estLue": false
    }
  ],
  "page": 0, "taille": 20, "total": 1, "pages": 1
}
```

`type` : `RESERVATION`, `ORDONNANCE`, `RUPTURE_STOCK`, `DISPONIBILITE`, `COMPTE`, `ADMIN`, `MESSAGE`.
`id` est un nombre en mode local, une chaîne si les notifications passent par le Kernel.

> **Changement** : `GET /me` renvoie désormais une page (`contenu[]`) au lieu d'un tableau, et le
> champ `destinataireId` disparaît (c'est toujours l'utilisateur connecté).

---

## 7. Administration `/api/admin`

### GET `/api/admin/stats` (admin)

Chiffres agrégés et anonymes (ADM-01) : voir la section 16 (seuil d'anonymat, `masques`,
`plusRecherches30j`). Les clés `patients`, `pharmaciens`, `pharmacies`, `searches30d` et
`reservations30d` sont conservées, mais un compteur de 1 à 4 vaut désormais `null`.

---

## 8. Géocodage `/api/geo` (Cameroun uniquement)

| Méthode | Route | Accès | Rôle |
|---|---|---|---|
| GET | `/api/geo/recherche?q=Nlongkak&lat=&lon=` | Public | Lieux correspondant au texte |
| GET | `/api/geo/inverse?lat=&lon=` | Public | Description d'une position |

`/recherche` : `[ { "label": "Nlongkak, Yaoundé", "lat": 3.88, "lon": 11.52 } ]` (`lat`/`lon`
facultatifs, pour privilégier les lieux proches).

`/inverse` : `{ "auCameroun": true, "label": "Nlongkak, Yaoundé" }` (`label` peut être `null`).

---

## 9. Fichiers `/uploads/...`

| Chemin | Accès |
|---|---|
| `/uploads/pharmacies/images/...`, `/uploads/medicaments/...` | Public |
| `/uploads/pharmacies/documents/...` (agrément, RC) | Admin, avec jeton |
| `/uploads/ordonnances/...` | Jamais : passer par `GET /api/ordonnances/{id}/fichier` |

Les documents légaux demandent le jeton : un simple `<a href>` ne suffit pas, il faut les
télécharger avec `fetch` et l'en-tête `Authorization`.

---

## Changements par rapport à l'ancien backend

Routes retirées (aucune n'était utilisée par le frontend), et leur remplacement :

| Ancienne route | À utiliser |
|---|---|
| `/api/commandes` (toutes) | Supprimées : les réservations remplacent les commandes |
| `GET /api/medicaments/search`, `search-by-category`, `search-by-dosage`, `search-by-forme`, `category/{c}`, `price-range`, `requires-prescription` | `GET /api/pharmacies/search` et `GET /api/medicaments/search-advanced` |
| `GET /api/pharmacies/search/name`, `search/nearby` | `GET /api/pharmacies/search` |
| `GET /api/reservations/patient/{id}` | `GET /api/reservations` |
| `GET /api/notifications/user/{id}`, `POST /api/notifications` | `GET /api/notifications/me` (les notifications sont créées par le backend) |
| `POST /api/pharmacies` | `POST /api/auth/register` avec `role=pharmacie` |
| `PUT /api/ordonnances/{id}/validate` | `PATCH /api/ordonnances/{id}/statut` |

Autres changements :

- La réponse de connexion peut contenir `user: null` et `profilRequis: true` (voir
  `POST /api/auth/login`).
- La connexion passe par le Kernel Yowyob. En développement (sans clé Kernel), le backend utilise
  des comptes locaux : même API, même format de réponse.
- Il n'y a plus de compte admin créé par mot de passe : un admin est une adresse listée dans
  `ADMIN_EMAILS` côté serveur, qui s'inscrit ou se connecte normalement.

<!-- ROUTES-PREVUES:DEBUT -->
---

# Partie 2 : routes prévues (v1, en cours de développement)

> **Attention, frontend** : les routes marquées *nouvelle* ou **à modifier** ne sont **pas encore
> disponibles** (ou pas encore sous cette forme). Tant qu'elles ne sont pas livrées, continuer
> d'utiliser les routes de la partie 1. Les chemins et les corps sont des propositions : ils peuvent
> encore bouger pendant que chaque lot écrit ses contrats d'API. Détail des règles métier :
> `docs/ProxyMedoc_Fonctionnalites_Backend.pdf` (l'identifiant, par exemple RES-04, renvoie à la
> fonctionnalité).

## Règles communes aux nouvelles routes

- **Rôles** : `patient`, `medecin` (habilité), `titulaire` (pharmacien responsable de l'officine),
  `preparateur`, `admin`, `auditeur`. Dans les tableaux, **Officine** = titulaire ou préparateur
  de l'officine du contexte actif (voir `POST /api/auth/contexte`).
- **Listes** : `?page=0&taille=20&tri=champ,asc` ; réponse `{ "contenu": [], "page", "taille", "total" }`.
- **Commandes** (POST, PUT, PATCH, DELETE) : en-tête `Idempotency-Key: <uuid>`, un par action. Si la
  requête est renvoyée avec la même clé (réseau coupé), le backend renvoie la même réponse sans
  refaire l'action.
- **Changements de statut** : une route par action (`/accepter`, `/refuser`…), jamais un statut libre.
  Envoyer la `version` lue ; si l'objet a changé entre-temps, le backend répond **409** : relire puis
  réessayer.
- **Erreurs** : même format que la partie 1. Codes : 400 données invalides · 401 non connecté ·
  403 rôle insuffisant · 404 introuvable **ou objet d'un autre utilisateur** · 409 transition interdite
  ou conflit · 413 fichier trop gros · 415 type de fichier refusé.
- **Montants** : en XAF, nombres entiers.
- **Stock public** : jamais de quantité exacte, seulement un indicateur (`DISPONIBLE`, `STOCK_FAIBLE`,
  `RUPTURE`) avec la date de mise à jour.

État : *existe* = déjà disponible, inchangé · **à modifier** = disponible mais va changer ·
*nouvelle* = à créer.

## 10. Bloc 1 · Comptes, rôles et droits

| Méthode | Route | Accès | Corps / remarque | ID | État |
|---|---|---|---|---|---|
| POST | `/api/auth/register` | Public | le Kernel envoie le lien de vérification de l'email ; connexion refusée (403 `EMAIL_NON_VERIFIE`) tant qu'il n'est pas vérifié | IDN-01 | **fait** |
| POST | `/api/auth/verify` | Public | { canal: email, token } ou { canal: telephone, defi, code } ; relais Kernel | IDN-01 | **fait** |
| POST | `/api/auth/verify/renvoyer` | Public | { canal: email, email } ou { canal: telephone, telephone } → { defi } ; relais Kernel ; 429 `TROP_DE_DEMANDES` + Retry-After au-delà de la limite | IDN-01 | **fait** |
| POST | `/api/auth/login` | Public |  | IDN-02 | existe |
| POST | `/api/auth/refresh` | Public | { refreshToken } → nouveaux jetons ; 401 si invalide ; relais Kernel | IDN-02 | **fait** |
| POST | `/api/auth/logout` | Public | { refreshToken } (+ jeton d'accès facultatif) ; toujours 200 ; relais Kernel | IDN-02 | **fait** |
| GET | `/api/auth/me` | Connecté |  | IDN-02 | existe |
| GET | `/api/patients/me` | Patient |  | IDN-03 | **fait** |
| PUT | `/api/patients/me` | Patient | { nom, prenom, telephone, dateNaissance } | IDN-03 | **fait** |
| POST | `/api/habilitations` | Médecin, Titulaire | multipart : numero, pieces (1 à 3), type facultatif | IDN-04 | **fait** |
| GET | `/api/habilitations/me` | Connecté |  | IDN-04 | **fait** |
| GET | `/api/admin/habilitations?statut=&page=&taille=` | Admin | DEMANDEE par défaut | IDN-05 | **fait** |
| POST | `/api/admin/habilitations/{id}/valider` | Admin | { dateExpiration } | IDN-05 | **fait** |
| POST | `/api/admin/habilitations/{id}/rejeter` | Admin | { motif } | IDN-05 | **fait** |
| POST | `/api/admin/habilitations/{id}/suspendre` | Admin | { motif } | IDN-05 | **fait** |
| GET | `/api/admin/habilitations/{id}/pieces/{n}` | Admin | pièce n° n (à partir de 1) | IDN-05 | **fait** |
| POST | `/api/admin/habilitations/{id}/reactiver` | Admin |  | IDN-05 | **fait** |
| GET | `/api/officine/personnel` | Titulaire |  | IDN-06 | **fait** |
| POST | `/api/officine/personnel` | Titulaire | invitation { email, role } | IDN-06 | **fait** |
| DELETE | `/api/officine/personnel/{id}` | Titulaire | annule une invitation ou retire un membre | IDN-06 | **fait** |
| GET | `/api/invitations/me` | Connecté | invitations reçues en attente | IDN-06 | **fait** |
| POST | `/api/invitations/{id}/accepter` | Connecté (l'invité) |  | IDN-06 | **fait** |
| POST | `/api/invitations/{id}/refuser` | Connecté (l'invité) |  | IDN-06 | **fait** |
| GET | `/api/auth/contextes` | Connecté | patient + officines du compte | IDN-08 | **fait** |
| POST | `/api/auth/contexte` | Connecté | { pharmacieId \| null } | IDN-08 | **fait** |
| POST | `/api/pharmacies` | Patient | multipart : fiche + agrément + RCCM | PHA-01 | **fait** |
| GET | `/api/pharmacies/mes-demandes` | Connecté | demandes d'ouverture du compte | PHA-01 | **fait** |
| GET | `/api/admin/pharmacies?statut=&page=&taille=` | Admin | EN_ATTENTE par défaut | PHA-02 | **fait** |
| POST | `/api/admin/pharmacies/{id}/valider` | Admin |  | PHA-02 | **fait** |
| POST | `/api/admin/pharmacies/{id}/rejeter` | Admin | { motif } | PHA-02 | **fait** |
| POST | `/api/admin/pharmacies/{id}/suspendre` | Admin | { motif } | PHA-02 | **fait** |
| POST | `/api/admin/pharmacies/{id}/rouvrir` | Admin |  | PHA-02 | **fait** |

Sans route : 
- IDN-07 : Pas de route : composant interne appelé par tous les blocs (**fait**, voir plus bas).

### Règles livrées (PHA-01, PHA-02, IDN-03 à IDN-08)

**Demande d'ouverture d'officine (PHA-01)**

- Un compte **patient** connecté (par exemple après la connexion Yowyob) envoie la fiche de
  l'officine en multipart : `pharmacyName`, `latitude`, `longitude` (obligatoires, au Cameroun),
  `pharmacyPhone`, `licence`, `rue`, `quartier`, `ville`, `pointRepere`, `adresse`, `horaires`,
  `contact`, et les fichiers `agrementMinsante` et `fichierRc` (obligatoires), `pharmacyImages`
  (3 au plus). Réponse **201** : la demande, au statut `EN_ATTENTE` (les documents ne sont pas
  renvoyés, seulement `documentsFournis`).
- Une seule demande en attente par compte (sinon 409) ; après un rejet, une nouvelle demande est
  possible. L'organisation Yowyob correspondante est créée, et les administrateurs sont notifiés.
  Si cette création échoue (ou si l'inscription n'avait pas de jeton), l'officine fonctionne sans :
  l'organisation manquante est **recréée en arrière-plan à chaque connexion** du titulaire ou du
  demandeur (`POST /api/auth/login`), hors demandes rejetées ; la connexion n'attend pas le Kernel.
- **À la validation** (PHA-02), le demandeur devient titulaire : son rôle passe à `pharmacie` et il
  est rattaché à l'officine. Tant qu'elle n'est pas validée, il reste patient ; en cas de rejet, il
  est notifié et voit le motif dans `GET /api/pharmacies/mes-demandes`.
- L'inscription directe avec `"role": "pharmacie"` sur `/api/auth/register` reste possible pour
  l'interface actuelle ; avec la connexion Yowyob (SSO), c'est cette route qu'il faut utiliser.

**Agrément des officines (PHA-02)**

```
EN_ATTENTE ──valider──► VALIDEE ──suspendre (motif)──► SUSPENDUE ──rouvrir──► VALIDEE
     └──rejeter (motif)──► REJETEE   (définitif : l'officine refait une demande)
```

- Toute autre transition répond **409** (`TRANSITION_INTERDITE`), de même que la seconde de deux
  décisions simultanées : une seule gagne.
- Le motif est obligatoire pour rejeter ou suspendre (255 caractères au plus) ; le titulaire est
  notifié et le retrouve dans `motifStatut` sur `GET /api/pharmacies/me`.
- Une officine non validée ou suspendue n'apparaît dans aucune liste ni recherche (fiche publique :
  404) et ne reçoit ni réservation, ni ordonnance, ni partage.
- Réponse des routes admin : fiche pharmacie admin (avec `agrementMinsante`, `fichierRc`,
  `motifStatut`, `statutMajLe`, `statutMajPar`, `dateCreation`). Liste : page `{ contenu, page,
  taille, total, pages }`, les plus anciennes demandes d'abord ; `statut=TOUTES` pour tout voir.
- L'ancienne route `PATCH /api/pharmacies/{id}/status` suit les mêmes règles (VALIDEE vaut
  « valider » depuis EN_ATTENTE et « rouvrir » depuis SUSPENDUE ; le retour à EN_ATTENTE n'est
  plus possible), avec un motif facultatif.

**Habilitations (IDN-04, IDN-05)**

```
DEMANDEE ──valider (dateExpiration)──► VALIDEE ──suspendre (motif)──► SUSPENDUE ──réactiver──► VALIDEE
    └──rejeter (motif)──► REJETEE              └── date d'expiration passée ──► EXPIREE
```

- Le type se déduit du rôle : `MEDECIN` pour un compte médecin, `PHARMACIEN_TITULAIRE` pour un
  compte pharmacie. Patient et admin : 403.
- Une seule demande en cours (DEMANDEE, VALIDEE ou SUSPENDUE) par personne : sinon **409**. Après
  un rejet ou une expiration, une nouvelle demande est possible.
- `dateExpiration` (AAAA-MM-JJ, dans le futur) est obligatoire pour valider. L'habilitation reste
  valide jusqu'à cette date incluse ; ensuite elle est `EXPIREE` sans intervention.
- Un médecin n'émet une ordonnance (`POST /api/prescriptions/{id}/emettre`) que si son habilitation
  est VALIDEE et non expirée : une suspension ou une expiration bloque **immédiatement** (403).
- Les pièces (PDF, JPG, PNG, 10 Mo au plus) ne sont jamais servies sous `/uploads` : seul
  l'administrateur les ouvre par `GET /api/admin/habilitations/{id}/pieces/{n}`.
- Réponse : `{ id, type, numero, statut, valide, motif, dateExpiration, dateDemande, dateDecision,
  nombrePieces }` ; l'admin reçoit en plus `pieces` (liens), `decidePar` et `titulaire`
  `{ id, nom, email, telephone, role, pharmacieId }`.
- Remplace la variable provisoire `MEDECINS_HABILITES`, supprimée.

**Profil patient (IDN-03)**

- `PUT /api/patients/me` : `null` ou absent = inchangé, `""` = effacé ; le nom ou le prénom reste
  obligatoire. `dateNaissance` facultative (AAAA-MM-JJ, pas dans le futur). Aucune donnée médicale.
- L'email est celui du compte Yowyob : il ne se modifie pas ici.

**Contrôle d'accès commun (IDN-07)**

Une seule règle pour toutes les routes, appliquée par le composant `ControleAcces` :

| Cas | Réponse |
|---|---|
| Non connecté sur une route protégée | **401** |
| Rôle insuffisant (patient sur une route officine, pharmacien sur une route admin…) | **403** |
| Habilitation absente, suspendue ou expirée (émettre une ordonnance…) | **403** |
| Objet d'un tiers (offre, médicament, réservation, ordonnance, garde d'une autre officine ou d'un autre patient ; officine non validée) | **404**, comme un objet absent : on ne révèle pas qu'il existe |

- **Changement** : modifier l'offre ou la fiche médicament d'une autre officine répondait 403 ;
  c'est désormais **404**. L'interface doit traiter 404 comme « introuvable ».
- Les droits ne sont pas mis en cache : le profil est relu à chaque requête et l'habilitation à
  chaque action, si bien qu'un retrait (suspension, perte du rôle) s'applique immédiatement.
- Chaque refus 403 ou 404-tiers est journalisé (journal `proxymedoc.acces`, niveau WARN) : nature
  (`403`, `403-role`, `404-tiers`), acteur (`#id/ROLE` ou `anonyme`), route et raison. Aucune
  donnée personnelle (ni email, ni jeton) n'y figure. Les 401 (appels anonymes) ne le sont pas.

**Personnel d'officine (IDN-06)**

```
INVITE ──accepter (l'invité)──► ACTIF ──retirer (titulaire)──► RETIRE
  ├──refuser (l'invité)──► REFUSE
  └──annuler (titulaire)──► ANNULE
```

- Le titulaire invite par email (`{ "email": "...", "role": "PREPARATEUR" | "TITULAIRE" }`, préparateur
  par défaut). Le compte peut ne pas encore exister : l'invitation l'attend. S'il existe, il est
  notifié. Réponse **201** : `{ id, utilisateurId, nom, email, telephone, role, statut, fondateur,
  dateInvitation, dateReponse }`.
- Refusé (**409**) : invitation ou membre déjà en cours pour cet email, compte médecin ou
  administrateur, le titulaire fondateur lui-même, plus de 20 membres et invitations. Email invalide : 400.
- Tant qu'il n'a pas accepté, l'invité n'a aucun droit. Une invitation adressée à un autre, ou un
  membre d'une autre officine : **404**. Une seconde réponse à la même invitation : 409.
- `GET /api/officine/personnel` : le titulaire fondateur (`fondateur: true`, `id: null`, non
  retirable), puis les membres actifs et les invitations en attente.
- Le retrait vaut **dès la requête suivante** du membre retiré (il retombe dans son contexte patient)
  et il est notifié. Le titulaire et l'officine sont notifiés quand un invité rejoint l'équipe ; le
  personnel actif reçoit les notifications de l'officine.

| Action | Préparateur | Titulaire |
|---|---|---|
| Lire la fiche (`GET /api/pharmacies/me`), les horaires, les gardes | ✓ | ✓ |
| Offres, stock, mouvements, alertes (`/api/officine/offres…`) | ✓ | ✓ |
| Réservations de l'officine (accepter, refuser, préparer…) | ✓ | ✓ |
| Modifier la fiche et les photos (`PUT /api/pharmacies/me…`) | 403 | ✓ |
| Horaires, exceptions, gardes (création, suppression, annulation) | 403 | ✓ |
| Personnel (`/api/officine/personnel`) | 403 | ✓ |
| Ordonnances papier (liste vide ; fiche : 404 ; vérification, transcription : 403) | — | ✓ |
| Ordonnances numériques partagées (`GET /api/prescriptions…`) | 403 | ✓ |
| Habilitation de pharmacien titulaire | 403 | ✓ |

Chaque action reste attribuée au compte personnel qui l'a faite (pas de code de session partagé).

**Contexte actif (IDN-08)**

- Une même personne peut être patiente et membre d'une ou plusieurs officines. Ses droits dépendent
  du **contexte choisi** : `POST /api/auth/contexte` avec `{ "pharmacieId": 12 }` (une officine) ou
  `{ "pharmacieId": null }` / corps vide (patient). Réponse : `{ success, user }`, le profil vu dans
  le nouveau contexte.
- Le choix est enregistré sur le compte : il vaut dès la requête suivante, sur tous les appareils,
  sans nouveau jeton. Les règles d'accès (rôle, officine, titulaire ou préparateur) lisent ce
  contexte à chaque requête.
- `GET /api/auth/contextes` : `[{ role: "patient" | "pharmacie" | "medecin" | "admin", pharmacieId,
  pharmacieNom, statutPharmacie, roleOfficine: "titulaire" | "preparateur", actif }]`. Le contexte
  patient vient toujours en premier.
- Officine dont on n'est pas membre actif : **404**. Médecin et administrateur n'ont qu'un contexte
  (le choix répond 403). Un contexte devenu invalide (membre retiré) retombe sur le contexte par défaut.
- Par défaut (rien de choisi) : un patient est patient, le titulaire fondateur est dans son officine.
  Un préparateur invité doit donc choisir l'officine pour y agir.
- `GET /api/auth/me` donne en plus `pharmacieId` et `roleOfficine` (`titulaire`, `preparateur` ou null).

## 11. Bloc 2 · Catalogue, stock et recherche

> **Décision (décembre 2026) : catalogue propre à chaque officine.** Il n'y a pas de référentiel
> commun : REF-01 à REF-03 sont abandonnés. Une **offre** est un médicament du catalogue d'une
> officine, avec son prix et son stock ; **son identifiant est celui du médicament**.
> Les routes marquées *faite (Bloc 2)* sont disponibles sur `main` (fusionnées avec la PR #6).
> Rôle « Officine » : un membre actif de l'officine (titulaire ou préparateur, bloc 1 : IDN-06),
> dans le contexte de cette officine (IDN-08). Répartition des droits : voir la section 10.

**Même produit d'un catalogue à l'autre.** Deux fiches désignent le même médicament quand leurs
**dénomination, dosage et forme galénique normalisés** sont égaux : sans accents ni majuscules,
espaces multiples réduits ; pour le dosage, virgule décimale = point et espaces ignorés
(« Amoxicilline 500 mg, gélule » = « AMOXICILLINE 500MG, Gelule » ; « 0,5 g » = « 0.5g »). La même
règle interdit les doublons dans un catalogue (400, y compris par les anciennes routes
`POST`/`PUT /api/medicaments`) et retrouve, dans le catalogue de l'officine à qui une ordonnance est
transmise, le médicament de chaque ligne (seules les offres actives comptent) :
`GET /api/prescriptions/{id}/correspondances`.

**Stock.** Trois quantités : **physique** (en rayon), **bloqué** (réservé, géré par le bloc 4) et
**disponible** = physique − bloqué. Le physique ne change **que par un mouvement** daté, signé et
motivé : `ENTREE` (quantité > 0), `SORTIE` (quantité > 0, retirée), `AJUSTEMENT` (signé, ≠ 0),
`INVENTAIRE` (la quantité comptée devient le physique). Un mouvement qui ferait descendre le
physique sous le bloqué est refusé (**409**). L'écriture est atomique : 10 sorties simultanées
sur 4 boîtes donnent exactement 4 succès.

**Seuil (STK-03).** Quand le disponible atteint le seuil (ou passe dessous), puis quand il tombe à
0, l'officine reçoit **une** notification (`RUPTURE_STOCK`), pas une à chaque mouvement.

**Public (STK-04).** Jamais de quantité : `indicateur` = `DISPONIBLE`, `STOCK_FAIBLE` (disponible ≤
seuil, ou ≤ 2 sans seuil), `RUPTURE` ou `NON_DELIVRABLE`, avec `prix` (XAF entiers) et `dateMaj`.
Les offres désactivées ou non publiées sont invisibles ; seules les offres publiées, actives,
délivrables et disponibles d'officines validées sortent dans la recherche.

**État d'une officine (PHA-04).** `etat` = `OUVERTE`, `FERMEE`, `DE_GARDE` ou `INCONNU` (pas
d'horaires), à l'heure du Cameroun. Ordre : garde **validée** en cours, puis exception du jour,
puis semaine. Ajouté à `/api/pharmacies`, `/validated`, `/with-stocks`, `/{id}`, `/{id}/details`,
`/me`, `/search` et `/api/recherche`. Les anciennes clés `garde` / `estDeGarde` valent désormais
« garde validée en cours » (la case cochée dans `PUT /me` n'a plus d'effet sur l'affichage).

| Méthode | Route | Accès | Corps / remarque | ID | État |
|---|---|---|---|---|---|
| GET | `/api/officine/offres?q=&etat=actives\|inactives\|toutes&sousSeuil=&page=&taille=` | Officine | page d'offres avec physique, bloqué, disponible | STK-01 | faite (Bloc 2) |
| POST | `/api/officine/offres` | Officine | { denomination, dosage, formeGalenique, categorie, description, exigeOrdonnance, imageUrl, noticeUrl, **prix**, uniteVente, quantiteInitiale, seuilAlerte, publiee, delivrable } → 201 ; même dénomination+dosage+forme déjà au catalogue → 400 | STK-01 | faite (Bloc 2) |
| GET | `/api/officine/offres/{id}` | Officine | 404 si la fiche n'a pas d'offre (une lecture ne crée jamais d'offre) ; prix, mouvement ou réactivation la créent **inactive** | STK-01 | faite (Bloc 2) |
| PATCH | `/api/officine/offres/{id}` | Officine | { prix?, uniteVente?, publiee?, delivrable?, seuilAlerte? } (le stock passe par les mouvements) | STK-01 | faite (Bloc 2) |
| POST | `/api/officine/offres/{id}/mouvements` | Officine | { type, quantite, motif } → 201 { mouvement, offre, alerte } ; 409 si sous le bloqué | STK-02 | faite (Bloc 2) |
| GET | `/api/officine/offres/{id}/mouvements?page=&taille=` | Officine | plus récent d'abord | STK-02 | faite (Bloc 2) |
| GET | `/api/officine/alertes` | Officine | offres actives au seuil ou en rupture | STK-03 | faite (Bloc 2) |
| GET | `/api/pharmacies/{id}/offres` | Public | indicateur, prix, dateMaj, reservable ; 404 si officine non validée | STK-04 | faite (Bloc 2) |
| POST | `/api/officine/offres/{id}/desactiver` | Officine | rien n'est supprimé | STK-05 | faite (Bloc 2) |
| POST | `/api/officine/offres/{id}/reactiver` | Officine |  | STK-05 | faite (Bloc 2) |
| GET | `/api/pharmacies/{id}` | Public | + `etat` | PHA-04 | faite (Bloc 2) |
| GET | `/api/pharmacies/{id}/horaires` | Public | { etat, semaine, exceptions (60 j), gardes validées à venir } | PHA-04 | faite (Bloc 2) |
| GET | `/api/officine/horaires` | Officine | idem + toutes ses gardes | PHA-04 | faite (Bloc 2) |
| PUT | `/api/officine/horaires` | Officine | { plages: [{ jour 1-7, ouverture "HH:mm", fermeture }] } ; remplace la semaine ; plusieurs plages par jour, sans chevauchement ; 24h/24 = 00:00-23:59 | PHA-04 | faite (Bloc 2) |
| POST | `/api/officine/horaires/exceptions` | Officine | { date, fermee } ou { date, ouverture, fermeture, libelle } ; remplace l'exception du jour | PHA-04 | faite (Bloc 2) |
| DELETE | `/api/officine/horaires/exceptions/{id}` | Officine | 204 | PHA-04 | faite (Bloc 2) |
| POST | `/api/officine/gardes` | Officine | { debut, fin } "AAAA-MM-JJTHH:mm" heure du Cameroun, 7 j max → EN_ATTENTE, admins notifiés ; chevauchement → 409 | PHA-04 | faite (Bloc 2) |
| GET | `/api/officine/gardes` | Officine |  | PHA-04 | faite (Bloc 2) |
| POST | `/api/officine/gardes/{id}/annuler` | Officine | en attente, ou validée pas encore finie | PHA-04 | faite (Bloc 2) |
| GET | `/api/admin/gardes?statut=EN_ATTENTE\|VALIDEE\|REJETEE\|ANNULEE\|TOUTES&page=&taille=` | Admin |  | PHA-04 | faite (Bloc 2) |
| POST | `/api/admin/gardes/{id}/valider` | Admin | 409 si déjà traitée ou si une garde validée chevauche | PHA-04 | faite (Bloc 2) |
| POST | `/api/admin/gardes/{id}/rejeter` | Admin | { motif } requis | PHA-04 | faite (Bloc 2) |
| GET | `/api/pharmacies/de-garde?date=AAAA-MM-JJ` | Public | aujourd'hui par défaut | PHA-04 | faite (Bloc 2) |
| GET | `/api/recherche?q=&lat=&lon=&tri=distance\|prix\|combine&rayon=&quartier=&page=&taille=` | Public | voir ci-dessous | REC-01, REC-02 | faite (Bloc 2) |
| GET | `/api/geo/recherche?q=` | Public | choisir un quartier | REC-02 | existe |
| GET | `/api/geo/inverse?lat=&lon=` | Public |  | REC-02 | existe |
| GET | `/api/recherche/ordonnance/{prescriptionId}?lat=&lon=&partielles=` | Patient | officines qui couvrent l'ordonnance, voir ci-dessous | REC-03 | **faite** |
| GET | `/api/pharmacies/{id}/itineraire?lat=&lon=` | Public |  | REC-04 | existe |

**`GET /api/recherche`.** `q` : 2 caractères au moins. `tri` par défaut : `combine` avec une position,
`prix` sinon ; `distance`, `combine` et `rayon` (km, ≤ 100) exigent `lat` et `lon` au Cameroun
(sinon 400). `quartier` ignore accents, casse et ponctuation (« mvog ada » = « Mvog-Ada »). Le dosage
demandé passe d'abord ; à égalité, l'ordre est stable (id officine puis médicament), donc les
pages ne se recouvrent pas. Réponse : `{ contenu, page, taille, total, pages }` ; chaque élément :
`medicamentId, denomination, dosage, formeGalenique, categorie, exigeOrdonnance, imageUrl, prix,
indicateur, dateMaj, dosageCorrespond, pharmacieId, pharmacieNom, quartier, adresseComplete, telephone,
latitude, longitude, distanceKm, distanceType (route | vol_oiseau | null), score, etat`.

**`GET /api/recherche/ordonnance/{prescriptionId}` (REC-03).** Pour le patient de l'ordonnance, qui
doit être active (sinon 409) ; 403 pour tout autre rôle, 404 si l'ordonnance ne lui appartient pas.
Seules les lignes restant à délivrer comptent (`quantite` = reliquat). Une officine validée couvre une
ligne si son catalogue a une offre **réservable** du même produit (même règle que la correspondance :
dénomination, dosage et forme normalisés), **vendue dans l'unité de la ligne** et avec **au moins le
reliquat disponible**. L'unité de vente (`uniteVente` de l'offre : boîte, flacon, tube…, 30 caractères
au plus) est comparée à l'`unite` de la ligne sans accents, casse ni pluriel (« Boîtes » = « boite »),
**sans conversion** : une offre d'une autre unité, ou dont l'officine n'a pas renseigné l'unité, ne
couvre pas la ligne. Seules les offres des médicaments de l'ordonnance sont lues (filtre sur la
dénomination normalisée en base, index `idx_medicament_denomination_normalisee` et
`idx_stock_reservable`). Par défaut, seules les officines qui couvrent **toutes** les lignes
sont renvoyées ; `partielles=true` ajoute celles qui en couvrent au moins une. Ordre : complètes
d'abord, puis nombre de lignes couvertes, distance à vol d'oiseau (si `lat`/`lon` au Cameroun), prix
total, id. Résultat **indicatif** (le stock peut changer avant la réservation), **sans aucune
quantité en stock** (STK-04). Chaque élément : `pharmacieId, pharmacieNom, quartier, adresseComplete,
telephone, latitude, longitude, distanceKm, distanceType, etat, complete, lignesCouvertes,
lignesTotal, prixTotal (prix × reliquat des lignes couvertes), lignes[]` ; chaque ligne : `ligneId,
denomination, dosage, forme, quantite, unite, couverte, medicamentId, prix, uniteVente, indicateur`.

**Anciennes routes, gardées pour le frontend actuel** (même format, comportement aligné) :

- `PUT /api/medicaments/{id}/stock` : prix arrondi au franc ; sur une fiche sans offre, l'offre est créée
  **inactive** (à réactiver par `POST /api/officine/offres/{id}/reactiver`) ; une `quantiteDisponible` différente
  devient un mouvement `INVENTAIRE` (409 si sous le bloqué). Réponse `{ success, stock (physique),
  disponible, bloque, prix }`.
- `DELETE /api/medicaments/{id}/stock` : **désactive** l'offre (204) ; plus de suppression.
- `POST /api/medicaments`, `/with-files` : le stock initial passe par un mouvement `ENTREE`.
- `meds` de `/api/pharmacies/{id}/details`, `/with-stocks` et `med` de `/search` : offres visibles
  seulement ; **plus aucune quantité** (ni `stock`, ni `disponible`, STK-04) : `indicateur`, `prix`
  entier et `dateMaj` à la place. Dans `/api/pharmacies/me`, l'officine voit tout : `stock` = physique, plus
  `disponible`, `bloque`, `seuilAlerte`, `publiee`, `delivrable`, `active`.
- `/api/pharmacies/search` et `POST /api/reservations` ne retiennent que les offres réservables.

À faire côté frontend : passer à `/api/recherche` et `/api/pharmacies/{id}/offres`, qui n'exposent
jamais la quantité (le frontend actuel affiche encore « X en stock » à partir de `stock`).

Sans route : 
- REF-01 à REF-03 : abandonnés (catalogue propre à chaque officine).
- REF-04 : données de démonstration au démarrage (DEMO_DATA_ENABLED), stock et horaires compris.

## 12. Bloc 3 · Ordonnances

| Méthode | Route | Accès | Corps / remarque | ID | État |
|---|---|---|---|---|---|
| POST | `/api/prescriptions` | Médecin | { patientId \| patientEmail } | ORD-01 | **disponible** |
| PUT | `/api/prescriptions/{id}/lignes` | Médecin | { version, lignes[] } ; brouillon uniquement | ORD-01 | **disponible** |
| DELETE | `/api/prescriptions/{id}` | Médecin | brouillon uniquement | ORD-01 | **disponible** |
| POST | `/api/prescriptions/{id}/emettre` | Médecin habilité | { version, dateExpiration? } | ORD-02 | **disponible** |
| GET | `/api/prescriptions?statut=&origine=&page=&taille=` | Patient, Médecin, Officine | filtré selon le rôle | ORD-03 | **disponible** |
| GET | `/api/prescriptions/{id}` | Patient, Médecin, Officine | avec reliquat par ligne | ORD-03 | **disponible** |
| POST | `/api/prescriptions/{id}/annuler` | Médecin | { version, motif } | ORD-04 | **disponible** |
| POST | `/api/prescriptions/{id}/remplacer` | Médecin | { version } ; renvoie le nouveau brouillon (201) | ORD-05 | **disponible** |
| GET | `/api/prescriptions/{id}/correspondances` | Officine destinataire | pour chaque ligne : `ligneId`, `ordre`, `denomination`, `dosage`, `forme`, `reliquat` et `offre` (l'offre correspondante de son catalogue, quantités comprises, ou `null`) ; 403 hors contexte officine, 404 si l'ordonnance ne lui est pas transmise | ORD-07 | **disponible** |
| POST | `/api/prescriptions/{id}/partages` | Patient | { pharmacieId } | PAR-01 | **disponible** |
| DELETE | `/api/prescriptions/{id}/partages/actif` | Patient | révoquer | PAR-02 | **disponible** |
| POST | `/api/prescriptions/{id}/partages/transferer` | Patient | { pharmacieId } | PAR-02 | **disponible** |
| POST | `/api/ordonnances-papier` | Patient | multipart { fichier, pharmacieId } ; remplace POST /api/ordonnances | PAP-01 | **disponible** |
| GET | `/api/ordonnances-papier?page=` | Patient, Officine | pagination à venir (liste complète pour l'instant) | PAP-01 | **disponible** |
| GET | `/api/ordonnances-papier/{id}` | Patient, Officine |  | PAP-01 | **disponible** |
| GET | `/api/ordonnances-papier/{id}/fichier` | Patient, Officine | téléchargement direct contrôlé ; lien à durée limitée avec TEC-03 | PAP-01 | **disponible** |
| POST | `/api/ordonnances-papier/{id}/verification` | Officine destinataire | { resultat, motif } | PAP-02 | **disponible** |
| POST | `/api/ordonnances-papier/{id}/transcription` | Officine destinataire | { lignes[] } ; renvoie l'ordonnance numérisée (201) | PAP-03 | **disponible** |

Sans route :
- ORD-06 : tâche planifiée (au démarrage puis chaque nuit à 1 h 15) ; l'ordonnance passe à `EXPIREE`.
- ORD-07 : prescrit, engagé, délivré et reliquat sont renvoyés par `GET /api/prescriptions/{id}`. Le
  bloc 4 les met à jour par l'interface interne `PrescriptionsEngagementUseCase`
  (`engager`, `desengager`, `delivrer`), dans sa propre transaction.
  Pour trouver l'offre d'une officine qui correspond à une ligne, il utilise
  `CorrespondancesUseCase.offreCorrespondante(pharmacieId, ligne)`.
- PAR-03 : automatique (expiration, annulation, correction, délivrance totale) : le partage passe à `TERMINE`.

**Règles du bloc 3 (déjà en place)**

- **Qui voit quoi** : le médecin voit les ordonnances qu'il a rédigées ; le patient, les siennes une
  fois émises (jamais les brouillons) ; l'officine, seulement celle qui lui est transmise, tant
  qu'elle est active. L'administrateur n'y a jamais accès (403). Tout autre cas répond 404.
- **Habilitation** : un médecin n'émet que si son compte a le rôle `medecin` **et** une habilitation
  `MEDECIN` validée par l'administrateur, non suspendue et non expirée (bloc 1, IDN-04/05 :
  `POST /api/habilitations`). Sinon : 403.
- **Lignes** : `referentielId` est l'`id` d'un médicament du catalogue d'une officine (il n'y a pas
  de référentiel commun). Seuls les médicaments dont l'offre est **active** et dont l'officine est
  **validée** sont acceptés ; sinon 400 « Médicament introuvable dans le référentiel ». 20 lignes
  au plus ; quantité de 1 à 999 ; `posologie` et `unite` obligatoires.
- **Émission** : code `ORD-AAAA-NNNNNN` (affichage seulement, ne donne aucun droit), expiration par
  défaut à 90 jours (1 an au plus), empreinte SHA-256, mention « Signature technique, sans valeur
  légale ». Une ordonnance émise ne se modifie plus (409 `TRANSITION_INTERDITE`).
- **Version** : chaque réponse contient `version`. La renvoyer dans les commandes ; si l'ordonnance a
  changé entre-temps : 409 `CONFLIT_VERSION`, il faut la relire.
- **Partage** : une seule officine à la fois. Le transfert et la révocation sont refusés (409) tant
  qu'une réservation en cours bloque des quantités chez l'officine actuelle.
- **Annulation, correction et expiration** : le partage prend fin et l'événement
  `PrescriptionCloturee` est publié pour que le bloc 4 libère les réservations ouvertes.
- **Correction (ORD-05)** : le médecin auteur corrige une ordonnance émise et encore valable.
  L'ancienne passe à `REMPLACEE` (`remplaceeParId`) ; la réponse est un nouveau brouillon
  (`remplaceId`) qui reprend les lignes, à modifier puis émettre (nouveau code). Refusé (409) dès
  qu'une quantité a été délivrée (il faut alors annuler le reliquat), tant qu'une réservation bloque
  des quantités, ou si l'ordonnance a déjà été corrigée. Le patient doit la retransmettre à une officine.
- **Ordonnance numérisée (PAP-03)** : `origine` vaut `NUMERISEE` (sinon `ELECTRONIQUE`). Elle n'a ni
  médecin ni signature ; elle ne s'annule ni ne se corrige par un médecin. Le filtre `origine=` de la
  liste permet de les distinguer.
- **Notifications** : jamais de nom de médicament, seulement le code de l'ordonnance.

**Ordonnance numérique (réponse)**

```json
{
  "id": "6f1c2e0a-8a51-4b8e-9d0e-3c1d2b7a9f10",
  "code": "ORD-2026-000001",
  "statut": "PARTIELLEMENT_DELIVREE",
  "version": 4,
  "origine": "ELECTRONIQUE",
  "medecinId": 2, "medecinNom": "Dr Paul Kamga",
  "patientId": 3, "patientNom": "Awa",
  "dateCreation": "2026-12-17T10:02:11", "dateEmission": "2026-12-17T10:05:40",
  "dateExpiration": "2027-03-17",
  "motifAnnulation": null,
  "empreinte": "7f07b0c2b08b4dac…",
  "mention": "Signature technique, sans valeur légale",
  "signature": "Signature technique, sans valeur légale",
  "remplaceId": null, "remplaceeParId": null, "ordonnancePapierId": null,
  "lignes": [
    { "id": 1, "ordre": 1, "referentielId": 1, "denomination": "Amoxicilline", "forme": "comprime",
      "dosage": "250mg", "posologie": "1 cp matin et soir", "duree": "7 jours",
      "quantitePrescrite": 3, "unite": "boîte", "quantiteEngagee": 1, "quantiteDelivree": 1, "reliquat": 1 }
  ],
  "partage": { "pharmacieId": 5, "pharmacieNom": "Officine Une", "depuis": "2026-12-17T10:06:00" }
}
```

`statut` : `BROUILLON`, `EMISE`, `PARTIELLEMENT_DELIVREE`, `TOTALEMENT_DELIVREE`, `ANNULEE`,
`EXPIREE` ou `REMPLACEE`. `mention` : texte à afficher selon l'origine (`null` pour un brouillon) ;
`signature` reste renseigné pour les seules ordonnances électroniques. La liste renvoie `{ "contenu": [...], "page": 0, "taille": 20, "total": 1 }`.

## 13. Bloc 4 · Réservation, délivrance et reçu

Jeton requis partout. Cycle : `EN_ATTENTE` → `VALIDE` → `EN_PREPARATION` → `PRETE` → `RETIREE`
(sorties : `REFUSEE`, `ANNULEE`, `EXPIREE`). Les actions exigent la `version` lue (409 si elle a changé).

| Méthode et route | Qui | Corps |
|---|---|---|
| `POST /api/reservations/multiple` | Patient | `{pharmacieId, lignes:[{medicamentId, quantite, lignePrescriptionId?}], dateLimite?, prescriptionId?}` |
| `POST /api/reservations/{id}/accepter` | Officine | `{version, dateRetrait?}` |
| `POST /api/reservations/{id}/refuser` | Officine | `{version, motif}` |
| `POST /api/reservations/{id}/preparer` | Officine | `{version}` |
| `POST /api/reservations/{id}/prete` | Officine | `{version}` |
| `POST /api/reservations/{id}/annuler` | Patient | `{version}` (avant la préparation) |
| `GET /api/reservations/{id}/code` | Patient | code de retrait |
| `POST /api/reservations/{id}/delivrer` | Titulaire habilité | `{version, codeRetrait, mode, reference?, lignes?:[{medicamentId, quantite}]}` |
| `GET /api/reservations/{id}` | Patient, officine | détail, lignes, historique |
| `GET /api/reservations/suivi?statut=&page=&taille=` | Patient, officine, admin | liste paginée |
| `GET /api/recus?page=&taille=` et `GET /api/recus/{id}` | Patient, officine | reçus |
| `POST /api/reservations/{id}/reorienter` | Patient | `{pharmacieId, dateLimite?}` : nouvelle demande dans une autre officine (RES-06) |
| `POST /api/recus/{id}/remplacer` | Titulaire habilité | `{motif, mode?, reference?}` : annule le reçu et en émet un nouveau lié (REG-03) |
| `GET /api/recus/{id}/pdf` | Patient, officine | reçu en PDF (REG-04) |

Règles : 3 boîtes au maximum par médicament et par patient, toutes réservations en cours confondues.
Une réservation `PRETE` doit être retirée dans les 2 heures, sinon elle passe à `EXPIREE` et le patient
est notifié. Une ordonnance close annule ses réservations ouvertes.

`mode` : `ESPECES`, `MOBILE_MONEY`, `ORANGE_MONEY`, `AUTRE`. Sans `lignes`, tout est délivré ; avec `lignes`,
un médicament absent n'est pas délivré et sa quantité est libérée.

L'annulation par le patient et les anciennes routes (`POST /api/reservations`,
`PATCH /api/reservations/{id}/statut`) restent disponibles pour le frontend actuel,
sauf le retrait (`RETIREE`), désormais refusé : il passe par `POST /api/reservations/{id}/delivrer`, qui émet le reçu.
Chaque étape est inscrite dans le journal d'audit (bloc 6), et toutes ces routes acceptent l'en-tête
`Idempotency-Key`.

**Réorienter (RES-06)** : seulement une réservation `REFUSEE`, `ANNULEE` ou `EXPIREE`, vers une autre
officine qui propose tous ses médicaments. L'ordonnance éventuelle y est transférée (PAR-02). Une
réservation n'est réorientée qu'une fois : elle garde le numéro de la nouvelle (`reorientee_vers`).
Rien n'est bloqué deux fois, puisque l'ancienne est déjà libérée. Réponse : `{id, statut, dateLimite}`.

**Corriger un reçu (REG-03)** : un reçu n'est jamais modifié. Il est annulé (motif requis) et remplacé
par un nouveau reçu, daté du jour de la correction et lié au précédent (`remplace_recu_id`). Seul le
règlement (mode, référence) se corrige : les quantités et le montant suivent la délivrance et le stock.
Un reçu déjà remplacé, ou d'une autre officine, renvoie 404. Réponse : `{id, remplace}`.

**Reçu en PDF (REG-04)** : mêmes droits que `GET /api/recus/{id}` (le reçu d'un tiers renvoie 404). Le
PDF est en texte simple (police Courier, encodage Windows-1252) : un caractère hors de cet encodage
s'affiche « ? ». Un reçu annulé porte la mention « REÇU ANNULÉ ».

## 14. Bloc 5 · Notifications et alertes

| Méthode | Route | Accès | Corps / remarque | ID | État |
|---|---|---|---|---|---|
| GET | `/api/notifications/me?nonLues=&page=&taille=` | Connecté | page `{ contenu[], page, taille, total, pages }` | NOT-02 | livrée |
| GET | `/api/notifications/me/non-lues` | Connecté | `{ count }` | NOT-02 | livrée |
| PATCH | `/api/notifications/{id}/lue` | Connecté | idempotent ; 404 si elle n'est pas à vous | NOT-02 | livrée |
| PATCH | `/api/notifications/me/lues` | Connecté | `{ success, count }` | NOT-02 | livrée |
| GET | `/api/notifications/flux` | Connecté | SSE (text/event-stream) | NOT-03 | livrée |
| GET | `/api/alertes` | Patient | mes alertes (statut ACTIVE, DECLENCHEE, EXPIREE) | NOT-04 | livrée |
| POST | `/api/alertes` | Patient | `{ medicamentId }` ou `{ denomination, dosage, forme }`, + `{ lat, lon, rayonKm }` | NOT-04 | livrée |
| DELETE | `/api/alertes/{id}` | Patient | 404 si elle n'est pas à vous | NOT-04 | livrée |
| GET | `/api/reservations/{id}/messages` | Patient, Officine (participants) | `{ messages[], ouverte }` | MSG-01 | livrée |
| POST | `/api/reservations/{id}/messages` | Patient, Officine (participants) | `{ texte }` (1 000 caractères au plus) | MSG-01 | livrée |

### Règles livrées

- **NOT-01, événements** : les autres blocs ne notifient jamais eux-mêmes. Ils publient un événement
  (catalogue : `domain/model/evenement/Evenements.java`) **dans la transaction de l'action** (table
  `evenement_sortant`, « outbox »). Si l'action est annulée, l'événement l'est aussi. Une tâche le
  distribue toutes les 2 s ; en cas d'échec (Kernel injoignable), nouvel essai après 5 s, 10 s,
  20 s… (au plus 1 h), abandon après 10 essais.
- **Messages neutres** (`MessagesNeutres`) : un numéro ou un code, jamais le nom d'un médicament, un
  diagnostic ni le motif d'un refus de soins (le patient le lit dans la réservation ou l'ordonnance).
  Un compte n'est prévenu qu'une fois par événement, et un événement rejoué ne crée pas de doublon.
- **Destinataires** : « officine » = titulaire + personnel actif de cette officine seulement ;
  le prescripteur apprend seulement qu'une ordonnance est « entièrement délivrée ».
- **NOT-02, source** : table locale par défaut. Avec `NOTIFICATIONS_KERNEL_ENABLED=true` (et
  `KERNEL_API_KEY`), le dépôt et la boîte passent par le Kernel NOTIFICATION (`/deliveries`,
  `/inbox`). Le format de ces appels **n'est pas encore vérifié** (la description de l'API du Kernel
  exige la clé) : ne pas activer avant cette vérification.
- **NOT-03, temps réel** : chaque événement SSE `notification` porte `{ type, date }`, **sans le
  message** ; le client relit `GET /me`. Un commentaire `ping` part toutes les 25 s. À la
  reconnexion, relire `GET /me` (un signal peut se perdre). Le jeton passe dans l'en-tête
  `Authorization` : utiliser un client SSE fondé sur `fetch` (`EventSource` ne permet pas d'en-tête).
- **NOT-04, alertes** : produit désigné par sa clé normalisée (dénomination, dosage, forme), rayon de
  5 km par défaut (20 au plus), zone au Cameroun, 30 jours, 20 alertes actives au plus, pas de
  doublon (409). Déclenchée quand le disponible d'une offre active, publiée et délivrable d'une
  officine validée repasse de 0 à au moins 1 (mouvement de stock) dans la zone : une seule
  notification (`DISPONIBILITE`), aucune réservation créée.
- **MSG-01, messages** : visibles du patient de la réservation et du personnel de son officine
  seulement (ni l'administrateur ni une autre officine : 404). Texte seul. L'autre partie reçoit une
  notification `MESSAGE` sans le texte. Fermeture 30 jours après la fin (409 ensuite) ; **provisoire** :
  la fin est approchée par la date limite de retrait, en attendant la date de clôture du nouveau
  modèle de réservation (bloc 4).

## 15. Bloc 6 · Traçabilité et socle technique

Détails, règles et choix : [docs/AUDIT.md](docs/AUDIT.md) ; sauvegarde : [docs/SAUVEGARDE.md](docs/SAUVEGARDE.md).

| Méthode | Route | Accès | Corps / remarque | ID | État |
|---|---|---|---|---|---|
| GET | `/api/admin/audit/verification` | Admin (le rôle Auditeur n'existe pas encore) | `{ valide, lignesVerifiees, premiereRupture: { rang, raison } \| null }` | AUD-02 | livrée |
| GET | `/api/audit?acteur=&objet=&du=&au=&page=&taille=&tri=` | Connecté | admin : tout (avec l'IP) ; titulaire : son officine ; les autres : leurs actions. `objet` = `TYPE` ou `TYPE:id` ; `du`, `au` = `AAAA-MM-JJ` | AUD-03 | livrée |
| GET | `/api/fichiers/{id}/lien` | Connecté | `{ url, expireLe }` (5 min). `id` : `ordonnance-{id}`, `habilitation-{id}-{n}`, `pharmacie-{id}-agrement\|rc` ; 404 si absent ou d'un tiers | TEC-03 | livrée |
| GET | `/api/fichiers/telecharger?jeton=` | Public (le jeton signé tient lieu d'autorisation) | le fichier ; 404 si le jeton est faux ou expiré | TEC-03 | livrée |
| GET | `/actuator/health` | Public |  | TEC-04 | existe |
| GET | `/actuator/metrics` | Admin | `http.server.requests` : volumes, statuts, médiane et centiles 95/99 | TEC-04 | livrée |
| GET | `/swagger-ui.html` | Public (désactivé en production) |  | TEC-06 | existe |
| GET | `/v3/api-docs` | Public (désactivé en production) |  | TEC-06 | existe |

Sans route :
- **AUD-01** : chaque action importante écrit dans le journal, dans sa propre transaction. Ce qui
  est enregistré (IP, application, correlationId…) est décrit dans docs/AUDIT.md.
- **AUD-04** : en-tête `Idempotency-Key` accepté par tous les POST, PUT, PATCH et DELETE d'un
  utilisateur connecté. Une requête rejouée reçoit la même réponse avec `Idempotent-Replayed: true` ;
  409 si la première est encore en cours, 422 si la clé a servi pour une autre route.
- **AUD-05** : les refus 403 et les 404 sur l'objet d'un tiers sont écrits dans le journal
  (`ACCES_REFUSE`) et dans les logs.
- **TEC-01** : champ version dans les corps et les réponses ; conflit → 409 (existait déjà).
- **TEC-02** : `?page=&taille=&tri=` sur toutes les listes. `tri=date`, `tri=-date` ou `tri=date,desc` ;
  offres de l'officine : `denomination`, `disponible`, `prix`. Un champ inconnu renvoie 400.
- **TEC-05** : `scripts/sauvegarde.sh` et `scripts/restaurer.sh` (essai de restauration documenté).
- **En-têtes** : `X-Correlation-Id` (renvoyé dans chaque réponse), `X-Client-Application` (facultatif,
  ex. `proxymedoc-web`, inscrit au journal), `Idempotency-Key`.

## 16. Bloc 7 · Administration et conformité

| Méthode | Route | Accès | Corps / remarque | ID | État |
|---|---|---|---|---|---|
| GET | `/api/admin/stats` | Admin | chiffres agrégés, seuil d'anonymat de 5 | ADM-01 | livrée |
| GET | `/api/patients/me/export` | Patient | JSON téléchargeable (`Content-Disposition: attachment`) | CNF-01 | livrée |
| POST | `/api/patients/me/effacement` | Patient | `{ motif? }` ; 409 si une demande est déjà en attente | CNF-02 | livrée |
| GET | `/api/patients/me/effacements` | Patient | ses demandes et le motif de la décision | CNF-02 | livrée (ajoutée) |
| GET | `/api/admin/effacements?statut=&page=&taille=` | Admin | page, les plus anciennes d'abord | CNF-02 | livrée |
| POST | `/api/admin/effacements/{id}/decider` | Admin | `{ decision: ACCEPTER\|REFUSER, motif }` ; 409 si déjà décidée | CNF-02 | livrée |
| GET | `/api/officine/exports/stock.csv` | Titulaire | CSV de l'officine du contexte actif | CNF-03 | livrée |
| GET | `/api/officine/exports/recus.csv?du=&au=` | Titulaire | dates `AAAA-MM-JJ`, incluses ; en-tête seul tant que le bloc 4 n'émet pas de reçus | CNF-03 | livrée |
| POST | `/api/signalements` | Patient | `{ pharmacieId, type: PRIX\|STOCK\|HORAIRES, offreId?, message }` | SIG-01 | livrée |
| GET | `/api/signalements/me` | Patient | ses signalements et les réponses | SIG-01 | livrée (ajoutée) |
| GET | `/api/officine/signalements?statut=&page=&taille=` | Officine (titulaire, préparateur) | page, sans l'identité du patient | SIG-01 | livrée |
| POST | `/api/officine/signalements/{id}/traiter` | Officine (titulaire, préparateur) | `{ reponse }` ; 404 autre officine, 409 déjà traité | SIG-01 | livrée |

### Règles livrées

- **ADM-01, seuil d'anonymat** : tout compteur de 1 à 4 vaut `null` et son nom figure dans
  `masques` (ex. `"pharmacies.validees"`) ; 0 reste affiché. Les sous-tableaux par statut suivent la
  même règle. `plusRecherches30j` : les 10 termes (sans accents ni majuscules) cherchés par **au
  moins 5 comptes différents** sur 30 jours ; les visiteurs non connectés ne comptent pas, faute de
  savoir combien de personnes ils sont.

  ```json
  {
    "patients": 120, "pharmaciens": 14, "medecins": null,
    "pharmacies": { "total": 18, "enAttente": null, "validees": 15, "suspendues": null, "rejetees": 0 },
    "searches30d": 1840, "reservations30d": 96,
    "ordonnances": { "EMISE": 40, "ANNULEE": null, "EXPIREE": 6, "REMPLACEE": null },
    "ordonnancesPapier": { "EN_ATTENTE": 7, "VALIDEE": 22 },
    "reservations": { "EN_ATTENTE": 9, "VALIDE": 31, "RETIREE": 50 },
    "plusRecherches30j": [ { "terme": "paracetamol", "personnes": 64, "recherches": 210 } ],
    "seuilAnonymat": 5,
    "masques": ["medecins", "pharmacies.enAttente", "pharmacies.suspendues", "ordonnances.ANNULEE", "ordonnances.REMPLACEE"]
  }
  ```

  Les brouillons d'ordonnance ne sont pas comptés. **À prévenir côté frontend** : un compteur peut
  désormais valoir `null` (afficher « < 5 »).
- **CNF-01, export** : `{ format: 1, genereLe, profil, ordonnances[], ordonnancesPapier[],
  reservations[] (avec leurs messages), alertes[], signalements[], demandesEffacement[],
  notifications[], recus[] }`. Les données sont relues par les cas d'usage des autres blocs avec le
  patient comme acteur : il ne reçoit que ce qu'il voit déjà (pas les brouillons des médecins, pas le
  fichier d'une ordonnance papier, à télécharger par sa route). `recus` est vide tant que le bloc 4
  n'émet pas de reçus.
- **CNF-02, effacement** : décision motivée (motif obligatoire, 1 000 caractères au plus). Refusée :
  le patient reçoit une notification neutre et lit le motif dans `GET /api/patients/me/effacements`.
  Acceptée, en **une seule transaction** :
  - compte anonymisé : nom « Patient supprimé », prénom, téléphone et date de naissance effacés,
    email remplacé par `efface-{id}@anonyme.invalid`, contexte actif effacé ;
  - supprimés : alertes de disponibilité, notifications ;
  - détachées du compte : recherches (gardées pour les statistiques anonymes) ;
  - texte remplacé : messages écrits par le patient, signalements ;
  - **conservés** (traçabilité pharmaceutique) : ordonnances électroniques et papier, partages,
    réservations et, plus tard, reçus. Ils restent rattachés au compte anonymisé.

  Le compte garde son lien au compte Yowyob : il ne peut ni se réinscrire avec un profil neuf ni
  agir (plus aucun rôle ; toute route, `/api/auth/me` compris, répond 403 « Ce compte a été
  supprimé… »). **Le compte Yowyob lui-même n'est pas supprimé** : l'API du Kernel ne le permet pas
  encore ; à ajouter quand elle le permettra. Aucune notification n'est envoyée à l'acceptation, le
  compte ne pouvant plus se connecter.
- **CNF-03, exports CSV** : séparateur `;`, UTF-8 avec BOM (Excel), fin de ligne CRLF. Une cellule
  commençant par `= + - @` est préfixée d'une apostrophe (injection de formule). Toujours l'officine
  du contexte actif : aucun paramètre ne permet d'en viser une autre, aucun export global. Le
  préparateur n'exporte pas (403).
  - `stock.csv` : `medicamentId;denomination;dosage;forme;physique;bloque;disponible;seuilAlerte;prixXaf;publiee;delivrable;active;majLe`.
  - `recus.csv` : `numero;emisLe;reservationId;produit;quantite;prixUnitaireXaf;montantXaf`, sans
    l'identité du patient. Les reçus viennent de `RecusPort` : le bloc 4 en fournit l'implémentation
    (et supprime `adapter/out/recus/RecusEnAttenteAdapter`) sans toucher au bloc 7.
- **SIG-01, signalements** : l'officine doit être validée et l'offre éventuelle (`offreId` = id
  public de l'offre, c'est-à-dire du médicament de son catalogue) lui appartenir, sinon 404. Message
  et réponse : 1 000 caractères au plus. L'officine ne reçoit **jamais** l'identité du patient (ni
  dans la liste, ni dans la notification). Notifications neutres de type `SIGNALEMENT` : à
  l'officine pour un nouveau signalement, au patient quand l'officine a répondu. Deux réponses
  simultanées : une seule est enregistrée (409 pour l'autre).
- **Nouvelles notifications** : `EffacementDemande` (admins, `ADMIN`), `EffacementRefuse` (patient,
  `COMPTE`), `SignalementRecu` (officine) et `SignalementTraite` (patient), de type `SIGNALEMENT`.
- Collection Postman : `docs/postman/bloc7-administration.postman_collection.json` ; scénario
  complet : `node scripts/e2e-bloc7.mjs`.

## 17. Routes actuelles qui seront remplacées

Elles restent disponibles tant que le frontend n'est pas passé aux nouvelles, puis elles sont supprimées.

| Route actuelle | Nouvelle route | ID |
|---|---|---|
| `PATCH /api/pharmacies/{id}/status` | `POST /api/admin/pharmacies/{id}/valider · rejeter · suspendre · rouvrir` | PHA-02 |
| `GET /api/pharmacies/validated` | `GET /api/pharmacies (ne renvoie que les validées)` | PHA-03 |
| `GET /api/pharmacies/with-stocks · GET /api/pharmacies/{id}/details` | `GET /api/pharmacies/{id}/offres` | STK-04 |
| `GET /api/pharmacies/search` | `GET /api/recherche` | REC-01 |
| `GET /api/medicaments · GET /api/medicaments/{id}` | `GET /api/referentiel · GET /api/referentiel/{id}` | REF-01 |
| `GET /api/medicaments/search-advanced` | `GET /api/referentiel/suggestions` | REF-03 |
| `POST /api/medicaments · POST /api/medicaments/with-files` | `POST /api/officine/offres (produit existant) ou POST /api/referentiel/propositions` | STK-01 · REF-02 |
| `PUT /api/medicaments/{id}` | `POST /api/referentiel/propositions` | REF-02 |
| `PUT /api/medicaments/{id}/stock` | `PUT /api/officine/offres/{id} (prix, seuil) + POST /api/officine/offres/{id}/mouvements (quantité)` | STK-01 · STK-02 |
| `DELETE /api/medicaments/{id}/stock` | `POST /api/officine/offres/{id}/desactiver` | STK-05 |
| `PATCH /api/reservations/{id}/statut` | `POST /api/reservations/{id}/accepter · refuser · preparer · prete · delivrer · annuler` | RES-02 à 05 |
| `POST · GET /api/ordonnances, GET /api/ordonnances/{id}, /{id}/fichier` | `/api/ordonnances-papier (mêmes opérations)` | PAP-01 |
| `PATCH /api/ordonnances/{id}/statut` | `POST /api/ordonnances-papier/{id}/verification` | PAP-02 |
| `GET /uploads/... (fichiers privés)` | `GET /api/fichiers/{id}/lien` | TEC-03 |

Inscription d'une pharmacie : `POST /api/auth/register` avec `role=pharmacie` sera remplacé par une
inscription normale suivie de `POST /api/pharmacies` (PHA-01).
<!-- ROUTES-PREVUES:FIN -->
