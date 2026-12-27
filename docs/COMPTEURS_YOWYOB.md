# Compteurs de consommation ProxyMédoc

Ce document est le livrable demandé par le *Dossier d'intégration Yowyob* (partie 1). Il contient :
- le tableau des compteurs métier que ProxyMédoc déclare sur DevStarter ;
- pour chaque compteur, les trois réponses demandées par le dossier.

Statut : **proposition à valider** avant la déclaration sur DevStarter.

## Règles retenues

- **Portée : l'organisation**, c'est-à-dire l'officine.
  - Chaque officine a son organisation Kernel (`pharmacie.organisation_id`).
  - Les patients et les médecins ne sont pas des organisations. On ne les limite pas.
- **Règle de santé :** une limite ne bloque jamais un patient, ni la délivrance d'un médicament, ni la réception d'une ordonnance.
  - Ce qui touche au soin passe au plus en `warn`.
  - Seules les tâches de gestion de l'officine peuvent passer en `block`.
- **Compteurs communs non redéclarés :**
  - les requêtes ;
  - les organisations et agences ;
  - les comptes utilisateurs, qui couvrent donc le personnel de l'officine ;
  - le stockage de fichiers, qui couvre donc les photos d'ordonnances papier.
- **Comptage :**
  - il se fait dans notre base, par officine et par période du plan (`periodStart` → `periodEnd`) ;
  - chaque objet est compté par son identifiant, pour qu'une même action renvoyée deux fois ne compte qu'une fois ;
  - on ne supprime jamais rien quand une limite est dépassée après coup ;
  - un compteur par mois (`rate`) compte les objets créés pendant la période, même s'ils sont annulés ensuite.
- **Officine sans organisation Kernel :**
  - quand la création de l'organisation Kernel échoue, ou qu'elle n'est pas tentée faute de jeton, l'inscription aboutit quand même, avec `organisation_id` vide (`ProfilService.rattacherOrganisation`) ;
  - une telle officine ne peut être rattachée à aucun plan tant que son organisation n'existe pas ;
  - depuis la PR #21, un rattrapage recrée l'organisation manquante à chaque connexion d'un titulaire ou d'un demandeur de l'officine (`ProfilService.rattraperOrganisations`, lancé en arrière-plan par `POST /api/auth/login`). Un échec est journalisé et retenté à la connexion suivante.

## Tableau des compteurs

| key | label | unit | period | scope | on_exceed |
|---|---|---|---|---|---|
| `proxymedoc.offres.count` | Médicaments au catalogue | count | | organization | block |
| `proxymedoc.transcriptions.per_month` | Ordonnances papier transcrites par mois | rate | month | organization | warn |
| `proxymedoc.ordonnances_recues.per_month` | Ordonnances électroniques reçues par mois | rate | month | organization | warn |
| `proxymedoc.reservations.per_month` | Réservations reçues par mois | rate | month | organization | warn |
| `proxymedoc.exports.per_month` | Exports CSV par mois | rate | month | organization | block |
| `proxymedoc.sms.per_month` | SMS envoyés par mois | rate | month | organization | degrade |

## Les trois questions, compteur par compteur

Pour chaque compteur, le dossier pose trois questions :
1. Peut-on le compter aujourd'hui ?
2. Que fait l'interface quand la limite est atteinte ?
3. Manque-t-il une donnée pour le compter ?

### `proxymedoc.offres.count` (bloc 2)
1. **Oui.** On compte les offres actives de l'officine :
   ```sql
   SELECT count(*) FROM stock WHERE pharmacie_id = :officine AND active;
   ```
   La limite se contrôle **partout où une offre devient active**. Depuis la PR #21, ce sont seulement :
   - la création d'une offre : `POST /api/officine/offres` (`OffreService.creer`) ;
   - la réactivation : `POST /api/officine/offres/{id}/reactiver` (`OffreService.reactiver`) ;
   - les anciennes routes de création : `POST /api/medicaments` et `POST /api/medicaments/with-files` (`CatalogueService.creer`) ;
   - les données de démonstration (`DonneesDemo`), à ne pas contrôler.

   Les chemins qui enregistrent un stock manquant ne comptent plus :
   - l'ancienne mise à jour du stock, `PUT /api/medicaments/{id}/stock` (`CatalogueService.majStock`), crée l'offre **inactive** ;
   - dans `OffreService.offreDe`, une écriture (`PATCH /api/officine/offres/{id}` ou `POST .../mouvements`) crée l'offre **inactive**, que seule la réactivation rend active ;
   - une lecture (`GET /api/officine/offres/{id}`, `GET .../mouvements`) ou une désactivation ne crée plus rien et répond 404 quand le médicament n'a pas d'offre.
2. **Interface :** le bouton « Ajouter un médicament » est désactivé, avec le message de la réponse 402. Les offres déjà présentes restent visibles et modifiables, mais une offre désactivée ne peut plus être réactivée.
3. **Aucune donnée ne manque.**

### `proxymedoc.transcriptions.per_month` (bloc 3)
1. **Oui.** On compte les ordonnances papier de l'officine transcrites pendant la période :
   ```sql
   SELECT count(*)
   FROM prescription p
   JOIN ordonnance o ON o.id = p.ordonnance_papier_id
   WHERE p.origine = 'NUMERISEE'
     AND o.pharmacie_id = :officine
     AND p.date_creation >= :debut
     AND p.date_creation < :fin;
   ```
   Une ordonnance papier ne peut être transcrite qu'une fois (`prescription.ordonnance_papier_id` est unique), donc chaque transcription ne compte qu'une fois.
2. **Interface :** le bouton « Transcrire » **reste actif**. Une fois la limite atteinte, seul un bandeau avertit l'officine. On ne bloque pas, car les lignes transcrites servent à réserver et à délivrer, et la règle de santé l'interdit.
3. **Aucune donnée ne manque.**

### `proxymedoc.ordonnances_recues.per_month` (bloc 3)
1. **Oui.** On compte les ordonnances électroniques transmises à l'officine pendant la période :
   ```sql
   SELECT count(DISTINCT pp.prescription_id)
   FROM partage_prescription pp
   JOIN prescription p ON p.id = pp.prescription_id
   WHERE pp.pharmacie_id = :officine
     AND p.origine = 'ELECTRONIQUE'
     AND pp.date_debut >= :debut
     AND pp.date_debut < :fin;
   ```
   - Une ordonnance retransmise à la même officine ne compte qu'une fois par période.
   - Les ordonnances papier transcrites sont exclues : elles sont déjà comptées dans `proxymedoc.transcriptions.per_month`.
2. **Interface :** l'ordonnance est **toujours** reçue, puisque c'est le patient qui l'envoie. Seul un bandeau d'avertissement s'affiche côté officine.
3. **Aucune donnée ne manque.**

### `proxymedoc.reservations.per_month` (bloc 4)
1. **Oui, avec la première version déjà en place** (`ReservationService`, table `reservation`). On compte les réservations reçues par l'officine pendant la période :
   ```sql
   SELECT count(*)
   FROM reservation
   WHERE pharmacie_id = :officine
     AND date_reservation >= :debut
     AND date_reservation < :fin;
   ```
   - `date_reservation` est de type `DATE`, donc sans heure. Si la période du plan ne commence pas à minuit, les réservations du premier et du dernier jour peuvent tomber dans la mauvaise période.
   - Aucune réservation n'est supprimée : une réservation annulée reste comptée, comme le veut la règle des `rate`.
   - **Le bloc 4 devra conserver ce comptage** quand il refera les réservations.
2. **Interface :** la réservation est **toujours** acceptée, puisque c'est le patient qui réserve. Seul un bandeau d'avertissement s'affiche côté officine.
3. **Il manque l'heure de la réservation.** Elle n'est nécessaire que si les périodes du plan ne commencent pas à minuit.

### `proxymedoc.exports.per_month` (bloc 7)
1. **Pas encore.** Les exports CSV (stock et reçus) ne laissent aucune trace aujourd'hui.
2. **Interface :** les boutons d'export sont désactivés jusqu'à la fin de la période, avec le message de la réponse 402.
3. **Il manque un journal des exports.** C'est une petite table (officine, type, date) à remplir à chaque export, à ajouter au bloc 7. On peut aussi s'appuyer sur le futur journal d'audit du bloc 6.

### `proxymedoc.sms.per_month` (bloc 5)
1. **Pas encore.** L'envoi par le Kernel est désactivé par défaut (`NOTIFICATIONS_KERNEL_ENABLED=false`), et rien ne compte les SMS par officine.
2. **Mode dégradé :** une fois la limite atteinte, plus aucun SMS ne part. La notification est remise par email ou dans l'application, et aucun message n'est perdu.
3. **Données manquantes :**
   - il faut confirmer le contrat de l'API de notification du Kernel ;
   - il faut enregistrer le canal utilisé pour chaque envoi (SMS ou email) dans la file d'événements du bloc 5.

## Compteurs envisagés et écartés
- **Personnel de l'officine** : il est déjà couvert par le compteur commun « comptes utilisateurs ».
- **Photos d'ordonnances papier** : elles sont déjà couvertes par le compteur commun « stockage de fichiers ».
- **Recherches et alertes des patients** : on ne limite pas les patients (règle de santé).
- **Signalements** : les limiter empêcherait les patients de signaler un problème.

## Questions à l'équipe Yowyob

Premières réponses reçues le 27/12/2026. Les questions 1, 3 et 4 n'ont pas été comprises : elles sont reformulées ci-dessous, avec leur contexte.

1. **Lire le plan d'une officine** (en attente)
   - Le dossier (§ 1.2) indique que `GET /api/client-applications/me` rend le plan « de l'organisation courante ».
   - Nous l'avons appelé le 26/12 sur `kernel-core-dev`, avec la clé de l'application. La réponse contient `allowedServices`, mais **aucun bloc `plan`**, et `organizationId` vaut `null`.
   - Chez nous, chaque officine est une organisation du Kernel, et chaque officine aura son propre plan. La clé, elle, désigne l'application entière.
   - **Question :** pour lire le plan de l'officine X, faut-il appeler cette route avec le jeton de l'utilisateur connecté, avec un en-tête qui désigne l'organisation, ou une autre route ? Et le plan est-il déjà renvoyé en développement ?
2. **SSO** (réponse reçue)
   - Réponse : le SSO se passe comme une connexion classique par YowAuth, à condition que nos adresses de retour soient enregistrées.
   - Conséquence : déclarer sur DevStarter l'adresse de retour du frontend (`/auth/callback` : `http://localhost:3000/auth/callback` en développement, et l'adresse de production).
3. **Format de l'erreur 402** (en attente)
   - Le dossier (§ 1.4) montre le refus 402 en JSON simple : `{"error": "plan_limit_reached", "limit", "used", "allowed", "periodEnd", "message"}`.
   - Le même dossier, en partie 2 (§ 2.8, API des partenaires), indique que les erreurs sont rendues en `application/problem+json`, avec un `code` métier et un `traceId`.
   - **Question :** pour le 402, lequel suivre ? Notre proposition : `application/problem+json`, avec `type`, `title`, `status` et `detail`, et les champs `limit`, `used`, `allowed` et `periodEnd` en plus.
4. **Clé absente du plan** (en attente)
   - Exemple : le plan d'une officine contient `limits`, mais sans la clé `proxymedoc.exports.per_month`, parce que l'administrateur ne l'a pas renseignée.
   - Le dossier dit qu'une limite absente « n'est pas infinie » et qu'il faut « la traiter comme une valeur nulle ». Mais son exemple de code (`if (limite != null && …)`) laisse alors tout passer, comme une limite `null`, qui veut dire « sans limite ».
   - **Question :** dans ce cas, faut-il **refuser** l'export (comme si la limite valait 0), ou le **laisser passer** (comme `null`) en le journalisant ?
5. **Recherche** (réponse partielle)
   - Réponse : les noms de collections sont propres à chaque application, et il faut suivre la règle de nommage du cahier.
   - Toujours en attente : la taille maximale d'un envoi `_bulk`, et ce qui se passe si une fiche du lot échoue.
