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
  - une telle officine ne peut être rattachée à aucun plan ;
  - un rattrapage est à prévoir, qui recrée l'organisation manquante. Il n'est pas encore codé.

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
   La limite se contrôle **partout où une offre devient active**. Dans le code actuel, ce sont :
   - la création d'une offre : `POST /api/officine/offres` (`OffreService.creer`) ;
   - la réactivation : `POST /api/officine/offres/{id}/reactiver` (`OffreService.reactiver`) ;
   - les anciennes routes de création : `POST /api/medicaments` et `POST /api/medicaments/with-files` (`CatalogueService.creer`) ;
   - l'ancienne mise à jour du stock : `PUT /api/medicaments/{id}/stock` (`CatalogueService.majStock`), qui crée une offre active si le médicament n'en a pas encore ;
   - l'enregistrement d'un stock manquant dans `OffreService.offreDe`, qui crée lui aussi une offre active quand le médicament n'en a pas. Il est appelé par toutes les routes `/api/officine/offres/{id}`, **y compris la simple lecture** `GET /api/officine/offres/{id}`, ainsi que par `PATCH`, `/desactiver`, `/reactiver` et `/mouvements` ;
   - les données de démonstration (`DonneesDemo`), à ne pas contrôler.

   Les deux chemins qui créent un stock manquant ne correspondent pas à un ajout voulu par le titulaire : les refuser en 402 n'aurait pas de sens, surtout pour une lecture. Il faudra plutôt qu'ils ne créent plus d'offre active.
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

## Questions à poser à l'équipe Yowyob
1. **Plan :** `/api/client-applications/me` est appelé avec la clé de l'application. Comment préciser l'officine dont nous voulons le plan ?
2. **SSO :** le lanceur v0.1.0 n'envoie que `organization_id` et `agency_id` à `/api/auth/sso/start`. Où et comment recevons-nous le jeton ?
3. **Erreur 402 :** peut-elle être servie en `application/problem+json`, en gardant `limit`, `used`, `allowed` et `periodEnd` ?
4. **Limite absente :** vaut-elle bien 0, seul `null` signifiant « sans limite » ?
5. **Recherche :** les noms de collections sont-ils réservés par application, et quelle est la taille maximale d'un envoi `_bulk` ?
