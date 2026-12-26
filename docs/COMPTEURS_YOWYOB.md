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
  - on ne supprime jamais rien quand une limite est dépassée après coup.

## Tableau des compteurs

| Clé | Libellé | Unité | Période | Portée | on_exceed |
|---|---|---|---|---|---|
| `proxymedoc.offres.count` | Médicaments au catalogue | count | aucune (état courant) | organization | block |
| `proxymedoc.transcriptions.count` | Ordonnances papier transcrites | count | mois | organization | block |
| `proxymedoc.ordonnances_recues.count` | Ordonnances électroniques reçues | count | mois | organization | warn |
| `proxymedoc.reservations.count` | Réservations reçues | count | mois | organization | warn |
| `proxymedoc.exports.count` | Exports CSV | count | mois | organization | block |
| `proxymedoc.sms.count` | SMS envoyés | count | mois | organization | degrade |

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
   Le contrôle se fait au moment de l'ajout d'une offre.
2. **Interface :** le bouton « Ajouter un médicament » est désactivé, avec le message de la réponse 402. Les offres déjà présentes restent visibles et modifiables.
3. **Aucune donnée ne manque.**

### `proxymedoc.transcriptions.count` (bloc 3)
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
2. **Interface :** le bouton « Transcrire » est désactivé, et un message explique que l'officine a atteint la limite de son plan.
   - La photo de l'ordonnance reste lisible.
   - Le patient peut toujours envoyer d'autres ordonnances papier ; ce n'est pas lui qu'on limite.
3. **Aucune donnée ne manque.**

### `proxymedoc.ordonnances_recues.count` (bloc 3)
1. **Oui.** On compte les ordonnances transmises à l'officine pendant la période :
   ```sql
   SELECT count(*)
   FROM partage_prescription
   WHERE pharmacie_id = :officine
     AND date_debut >= :debut
     AND date_debut < :fin;
   ```
2. **Interface :** l'ordonnance est **toujours** reçue, puisque c'est le patient qui l'envoie. Seul un bandeau d'avertissement s'affiche côté officine.
3. **Question à trancher :** faut-il exclure les ordonnances papier transcrites ? Elles sont transmises automatiquement à l'officine, donc elles comptent ici et aussi dans le compteur des transcriptions. Je propose de les exclure (`origine = 'ELECTRONIQUE'`).

### `proxymedoc.reservations.count` (bloc 4)
1. **Pas encore** : le bloc 4 n'est pas livré. Une fois livré, on comptera les réservations reçues par l'officine pendant la période, chacune par son identifiant.
2. **Interface :** la réservation est **toujours** acceptée, puisque c'est le patient qui réserve. Seul un bandeau d'avertissement s'affiche côté officine.
3. **Il manque le bloc 4.**

### `proxymedoc.exports.count` (bloc 7)
1. **Pas encore.** Les exports CSV (stock et reçus) ne laissent aucune trace aujourd'hui.
2. **Interface :** les boutons d'export sont désactivés jusqu'à la fin de la période, avec le message de la réponse 402.
3. **Il manque un journal des exports.** C'est une petite table (officine, type, date) à remplir à chaque export, à ajouter au bloc 7. On peut aussi s'appuyer sur le futur journal d'audit du bloc 6.

### `proxymedoc.sms.count` (bloc 5)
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
Elles reprennent l'annexe du dossier.
1. **Limite absente du plan :** faut-il vraiment la traiter comme 0 ? Pour un compteur en `warn`, nous proposons de la traiter comme illimitée.
2. **Changement de plan en cours de période :** l'usage repart-il de zéro, ou garde-t-il ce qui a déjà été consommé ?
3. **Format de la réponse 402 :** peut-elle aussi être servie en `application/problem+json`, avec `code` et `traceId` ?
4. **Accès simultanés :** pouvez-vous confirmer qu'un contrôle fait dans la transaction d'écriture, avec un verrou sur la ligne de l'officine, suffit ?
5. **SSO :** le lanceur n'envoie que `organization_id` et `agency_id`. Comment `/api/auth/sso/start` peut-il authentifier l'utilisateur sans jeton ?
6. **Recherche :**
   - quels noms de collections utiliser (`proxymedoc-pharmacies`, `proxymedoc-offres`) ?
   - les champs sont-ils libres en plus du nom et des coordonnées (latitude, longitude) ?
   - quelle limite de taille pour un envoi en `_bulk` ?
