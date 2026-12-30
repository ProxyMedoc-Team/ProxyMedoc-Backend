# Bloc 6 · Journal d'audit, idempotence et socle technique

Ce document décrit ce que fait le backend pour les exigences AUD-01 à AUD-05 et TEC-02 à TEC-05,
et les choix faits là où le cahier laissait une marge. Les routes sont dans
[API_ROUTES.md](../API_ROUTES.md), section 15.

## 1. Journal d'audit (AUD-01)

Chaque action importante écrit **une ligne** dans la table `journal_audit` (migration
`014-bloc6-audit.sql`), **dans la même transaction que l'action** : si l'écriture du journal échoue,
l'action est annulée, et une action annulée ne laisse aucune ligne.

### Ce qui est enregistré

| Colonne | Contenu |
|---|---|
| `acteur_id`, `role` | Identifiant du compte (jamais l'email) et son rôle |
| `contexte_type`, `contexte_id` | Officine concernée (`OFFICINE`, id), quand il y en a une |
| `objet_type`, `objet_id` | Objet touché : `RESERVATION`, `PRESCRIPTION`, `MOUVEMENT_STOCK`… |
| `action` | Code de l'action : `RESERVATION_STATUT_MODIFIE`, `AGREMENT_DECIDE`… |
| `ancien_statut`, `nouveau_statut` | Codes de statut avant et après |
| `date_utc` | Date UTC, à la microseconde (la précision que garde PostgreSQL) |
| `ip` | Adresse IP du client (celle posée par le proxy si `RENVOI_PROXY_DE_CONFIANCE=true`) |
| `application` | Client qui a appelé : en-tête `X-Client-Application` (ex. `proxymedoc-web`), sinon `proxymedoc-backend` |
| `correlation_id` | Identifiant de la requête (en-tête `X-Correlation-Id`, renvoyé dans chaque réponse) |
| `rang` | Ordre dans la chaîne |
| `empreinte_precedente`, `empreinte` | Chaînage SHA-256 (voir § 2) |

**Jamais de contenu médical ni de texte libre.** Le modèle (`EvenementAudit`) n'accepte que des
identifiants numériques ou UUID et des codes en majuscules. La base impose les mêmes contrôles :
un email ou une phrase sont refusés même par une requête SQL directe.

### Actions journalisées

- **Ordonnances papier** : dépôt, changement de statut, vérification.
- **Prescriptions** : brouillon créé, lignes modifiées, brouillon supprimé, émission, annulation,
  remplacement, transcription, expiration.
- **Partages** : partage, révocation, transfert.
- **Réservations** : création, changement de statut, expiration.
- **Stock** : chaque mouvement appliqué (entrée, sortie, inventaire, ajustement) ; désactivation,
  réactivation et retrait d'une offre.
- **Décisions d'admin** :
  - agrément d'une officine ;
  - demande, décision et expiration d'une habilitation ;
  - demande d'effacement ;
  - validation et rejet d'une garde.
- **Officine** : traitement d'un signalement, retrait d'un membre du personnel.
- **Fichiers privés** : chaque lien de téléchargement émis (TEC-03).
- **Refus d'accès** (AUD-05, § 4).

Les reçus (bloc 4) devront appeler `AuditMetier` de la même façon quand ils seront livrés.

### Acteur système

Une action sans utilisateur est enregistrée avec l'acteur `0` et le rôle `SYSTEM`. C'est le cas des
tâches planifiées (expiration des réservations et des prescriptions) et des données de
démonstration. Un refus d'accès sans compte utilise l'acteur `0` avec le rôle `ANONYME`.

### Limite à connaître

Pour garantir une chaîne sans fourche, chaque écriture verrouille la ligne unique
`journal_audit_chaine` jusqu'à la fin de sa transaction. **Les actions auditées passent donc une
par une.** C'est largement suffisant à l'échelle de ProxyMédoc (quelques actions par seconde). Si
cela devenait un goulot, il faudrait passer à une chaîne par officine ou à un scellement par lots.

## 2. Journal non modifiable (AUD-02)

- **Ajout seulement** : des déclencheurs PostgreSQL refusent `UPDATE`, `DELETE` et `TRUNCATE` sur
  `journal_audit`, quel que soit le compte.
  - Le propriétaire de la table peut désactiver ces déclencheurs. En production, l'application
    devrait se connecter avec un rôle PostgreSQL **qui n'est pas propriétaire** des tables (à prévoir
    avec l'hébergement).
- **Chaîne d'empreintes** : l'empreinte d'une ligne est le SHA-256 de tous ses champs et de
  l'empreinte de la ligne précédente. La première ligne cite `000…0` (64 zéros). La tête courante
  est gardée dans `journal_audit_chaine`.
- **Vérification** : `GET /api/admin/audit/verification` relit toute la chaîne dans l'ordre et
  recalcule chaque empreinte. Elle signale la première anomalie :
  - `CHAINAGE_ROMPU` : une ligne supprimée ou insérée ;
  - `EMPREINTE_INVALIDE` : un champ modifié ;
  - `TETE_INCOHERENTE` : des lignes retirées en fin de chaîne.

  Réponse :

  ```json
  { "valide": false, "lignesVerifiees": 41, "premiereRupture": { "rang": 42, "raison": "EMPREINTE_INVALIDE" } }
  ```

## 3. Consultation (AUD-03)

`GET /api/audit?acteur=&objet=&du=&au=&page=&taille=&tri=`

- **Admin** : tout le journal. Il est le seul à voir l'adresse IP.
- **Titulaire** : les événements de son officine (contexte `OFFICINE`).
- **Les autres** (patient, médecin, préparateur) : leurs propres actions.
- Le périmètre s'ajoute aux filtres : demander un autre acteur ou une autre officine que les siens
  renvoie une liste vide.
- `objet` vaut un type (`RESERVATION`) ou un type et un identifiant (`RESERVATION:42`). `du` et `au`
  sont des dates incluses (`AAAA-MM-JJ`, en UTC).

**Rôle Auditeur** : le cahier le prévoit pour AUD-02 et AUD-03, mais il n'existe pas encore dans
les rôles du projet. L'admin en tient lieu. L'ajouter demandera un rôle de lecture seule et une
façon de créer ces comptes.

## 4. Refus d'accès (AUD-05)

Les refus 403 (rôle insuffisant ou règle métier) et les 404 renvoyés pour l'objet d'un tiers sont :

- écrits dans le logger `proxymedoc.acces` (acteur, méthode, nature, correlationId) ;
- inscrits au journal d'audit : action `ACCES_REFUSE`, objet `REQUETE` dont l'identifiant est le
  correlationId de la requête, et nature (`REFUS_403`, `REFUS_403_ROLE`, `REFUS_404_TIERS`) dans le
  nouveau statut.

Ni le chemin ni le message ne sont enregistrés : ils peuvent contenir des données personnelles.
L'écriture se fait dans sa propre transaction, puisque celle de l'action refusée est déjà annulée.
Si le journal est indisponible, le client reçoit quand même sa réponse, et l'incident est signalé
dans les logs.

## 5. Idempotence (AUD-04)

Tout `POST`, `PUT`, `PATCH` ou `DELETE` d'un utilisateur connecté peut porter l'en-tête
`Idempotency-Key`. Une clé fait 1 à 100 caractères : lettres, chiffres, `_ . : -`. Un UUID convient.

| Situation | Réponse |
|---|---|
| Première requête | Exécutée normalement ; la réponse est mémorisée 24 h |
| Même requête rejouée (même compte, clé, méthode, chemin et paramètres) | **La même réponse**, sans refaire l'action, avec l'en-tête `Idempotent-Replayed: true` |
| Même clé, première requête encore en cours | 409 `IDEMPOTENCE_EN_COURS` (réessayer un peu plus tard) |
| Même clé pour une autre route ou une autre méthode | 422 `IDEMPOTENCE_CLE_REUTILISEE` |
| Clé mal formée | 400 `IDEMPOTENCE_CLE_INVALIDE` |

- Les clés sont propres à chaque compte : deux utilisateurs peuvent employer la même sans jamais
  voir la réponse de l'autre.
- Sans compte (connexion, inscription), l'en-tête est ignoré.
- **Ce qui n'est pas mémorisé** : une erreur serveur (5xx) ou une réponse de plus de 1 Mo. La clé
  est alors libérée et la commande pourra être refaite.
- Les réponses de plus de 24 h et les réservations de clé restées « en cours » plus de 10 minutes
  (arrêt du serveur en pleine requête) sont purgées toutes les heures (`IDEMPOTENCE_PURGE_CRON`).
- Les erreurs renvoyées par la chaîne de sécurité (401, 403 sur le rôle) passent avant ce filtre :
  elles ne sont pas mémorisées.

## 6. Tri des listes (TEC-02)

Toutes les listes paginées acceptent `?page=&taille=&tri=`.

- **Écriture** : `tri=champ` (croissant), `tri=-champ` ou `tri=champ,desc` (décroissant).
- **Champ refusé** : un champ non permis est refusé (400) avec la liste des champs acceptés.
- **Sans `tri`** : chaque liste garde son ordre habituel.

| Liste | Champs |
|---|---|
| Admin : officines, habilitations, gardes, demandes d'effacement | `date` |
| Notifications, signalements de l'officine, prescriptions, journal d'audit | `date` |
| Mouvements d'une offre | `date` |
| Offres de l'officine | `denomination` (défaut), `disponible`, `prix` |
| Recherche publique | son propre `tri=distance\|prix\|combine` (inchangé) |

## 7. Fichiers privés (TEC-03)

`GET /api/fichiers/{id}/lien` (connecté) vérifie le droit d'accès, puis renvoie
`{ url, expireLe }`. L'`url` (`/api/fichiers/telecharger?jeton=…`) est valable **5 minutes**
(`FICHIERS_DUREE_LIEN`) et peut s'ouvrir sans en-tête d'authentification, dans un onglet ou une
balise `<img>`. Chaque lien émis est audité.

| `id` | Qui peut obtenir le lien |
|---|---|
| `ordonnance-{id}` | Le patient et la pharmacie destinataire |
| `habilitation-{id}-{numero}` | Le demandeur et l'admin |
| `pharmacie-{id}-agrement`, `pharmacie-{id}-rc` | Le demandeur, le titulaire et l'admin |

- Le jeton est signé (HMAC-SHA256). Modifier le fichier visé ou prolonger l'échéance le rend
  invalide.
- **En production, `FICHIERS_SECRET_LIENS` doit être défini** (et commun à toutes les instances).
  Sinon une clé aléatoire est tirée au démarrage et les liens émis deviennent invalides au
  redémarrage.
- Les photos publiques restent servies sous `/uploads`.

## 8. Supervision (TEC-04)

- `GET /actuator/health` est public. `GET /actuator/metrics` est réservé à l'admin.
- `GET /actuator/metrics/http.server.requests` donne :
  - le nombre de requêtes par route et par statut, d'où le taux d'erreurs ;
  - les temps de réponse : médiane, 95e et 99e centiles.
- Les logs ne contiennent ni mot de passe, ni jeton, ni code de vérification. Les refus n'y
  écrivent ni chemin ni email.

## 9. Sauvegarde (TEC-05)

Voir [SAUVEGARDE.md](SAUVEGARDE.md).

## 10. Point à trancher : effacement (CNF-02) et journal non modifiable

Une fois un compte effacé, `acteur_id` ne désigne plus qu'un compte anonymisé : le journal est donc
pseudonymisé par construction. En revanche, la colonne `ip` est une donnée personnelle qui ne peut
pas être effacée sans casser la chaîne. Il faut **justifier sa conservation** dans la politique de
confidentialité (sécurité, obligation de traçabilité), avec une durée, ou décider de ne plus la
collecter.
