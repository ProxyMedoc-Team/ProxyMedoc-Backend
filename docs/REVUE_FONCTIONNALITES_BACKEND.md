# Revue de « ProxyMédoc — Fonctionnalités du backend » (v0.1)

> Document relu : `docs/ProxyMedoc_Fonctionnalites_Backend.pdf` (v0.1 du 11/12/2026, 24 pages).
> Revue du 17/12/2026 : cohérence interne, problèmes, dépendances entre les 7 blocs, écarts avec le code actuel.
> Les identifiants (ORD-04, PAR-02…) renvoient aux fonctionnalités du PDF.

## Synthèse

Le document est **solide** :
- il est clair et chaque fonctionnalité a un identifiant, une priorité et ses routes ;
- il distingue ce que fournit Yowyob de ce qui reste à coder ;
- ses principes transverses sont bons : objet d'un tiers → 404, une action dédiée par transition, idempotence, audit, montants en XAF entiers.

Trois points sont à corriger avant de lancer les lots :
1. **Découpage** : les blocs 2, 3 et 4 dépendent les uns des autres en boucle, ce que le schéma de la section 2 ne montre pas.
2. **Incohérences internes** : quelques erreurs d'identifiants et de statuts.
3. **Règles métier incomplètes** : notamment le stock qui peut rester bloqué jusqu'à 30 jours sans réponse de l'officine.

---

## 1. Dépendances entre blocs

### Ce qui va bien

- **Bloc 1 (comptes et droits)** et **bloc 6 (socle)** servent de fondations : tous les autres blocs les utilisent, eux n'utilisent personne. C'est sain.
- **Bloc 5 (notifications)** ne fait que recevoir des événements (« les autres blocs n'envoient jamais de notification eux-mêmes »). Ce découplage est bon.
- **Bloc 7 (administration)** se contente de lire les données des autres et vient en dernier. Rien à signaler.

### Le problème : les blocs 2, 3 et 4 tournent en boucle

Selon le schéma de la section 2, les dépendances vont dans un seul sens (2 → 3 → 4). Le texte des fonctionnalités crée pourtant des dépendances dans l'autre sens :

| Dépendance cachée | Fonctionnalité | Effet |
|---|---|---|
| Bloc 3 → bloc 4 | ORD-04 : annuler une ordonnance « libère les réservations ouvertes » | Le bloc 3 doit appeler le bloc 4 |
| Bloc 3 → bloc 4 | PAR-02 : le transfert est refusé « tant qu'une réservation bloque des quantités » | Le bloc 3 doit interroger le bloc 4 |
| Bloc 3 → bloc 4 | PAR-03 : l'accès prend fin à la « délivrance totale » | Le bloc 3 doit savoir ce que le bloc 4 a délivré |
| Bloc 2 → bloc 3 | REC-03 : officines qui couvrent une ordonnance (classée dans le bloc 2) | Le bloc 2 doit lire les prescriptions |
| Bloc 4 → blocs 2 et 3 | RES-01 et RES-04 dans une seule transaction | Normal, puisque le bloc 4 orchestre, à condition que les blocs 2 et 3 ne le rappellent jamais |

Le tableau d'organisation (section 4) en est faussé :
- le lot C (ordonnances) n'attend que « A, B », alors qu'il a besoin de D ;
- le lot B n'indique pas qu'il a besoin de C.

En pratique, les lots B, C et D ne peuvent donc pas avancer chacun de leur côté.

### Corrections proposées (sans rien retirer au fonctionnel)

1. **Un seul sens de dépendance** : 1, 6 ← 2 ← 3 ← 4 ← 5, 7. Un bloc n'appelle que des blocs placés avant lui. Quand il doit prévenir un bloc placé après lui, il publie un événement.
2. **ORD-04** : le bloc 3 annule le reliquat et publie l'événement « prescription annulée ». Le bloc 4 réagit en libérant les réservations. Comme RES-04 revérifie l'ordonnance au moment de délivrer, rien n'est perdu si l'événement est traité en retard.
3. **PAR-02 et PAR-03** : le bloc 3 enregistre lui-même les engagements **par officine**, ORD-07 ayant déjà la notion d'« engagé ». Il vérifie alors ses propres données sans interroger le bloc 4.
4. **REC-03** : déplacer la fonctionnalité dans le bloc 3 (ou le 4). Elle appelle alors la recherche du bloc 2, et non l'inverse.
5. **Interfaces explicites** :
   - le bloc 2 expose `bloquer`, `liberer` et `consommer`, qui existent déjà dans `StockRepositoryPort` ;
   - le bloc 3 expose `engager`, `desengager` et `delivrer` ;
   - seul le bloc 4 appelle ces interfaces.
6. **Assumer un monolithe modulaire** : une seule base de données, et les interfaces des blocs 2 et 3 s'exécutent dans la transaction de l'appelant. Sans cette précision, la règle « on ne passe jamais par les tables des autres » est incompatible avec « tout se fait dans une seule transaction ».
7. **Un seul propriétaire pour la table `pharmacie`** : PHA-01 et PHA-02 sont dans le bloc 1, PHA-03 et PHA-04 dans le bloc 2, si bien que deux blocs écrivent la même table. Cela contredit « chaque bloc possède ses tables » : il faut regrouper toutes les fonctionnalités PHA dans un seul bloc.
8. **Publier les événements après le commit** : une notification ne doit partir qu'une fois la transaction validée (table d'événements de type « outbox »). Sinon, un patient peut être prévenu d'une action annulée en base.

---

## 2. Incohérences internes

- **Section 4, organisation à 4 personnes** : le texte dit « A prend l'audit et l'idempotence (AUD, TEC-01) ». Or TEC-01 est le verrou optimiste ; l'idempotence est AUD-04. Par ailleurs, D (le lot le plus lourd) se voit aussi confier les notifications.
- **TEC-01** : le champ version n'est prévu que sur les réservations, prescriptions et stocks. Les autres objets qui changent de statut (habilitations, officines, ordonnances papier, reçus) en ont aussi besoin, conformément au principe « une seule action gagne ».
- **REC-04 et PHA-03** sont marqués « À CODER », alors que le texte dit « déjà dans notre code » et que leurs routes sont marquées « existe ».
- **TEC-04** demande d'exposer `/actuator/metrics` aux administrateurs, alors que le backend vient de retirer cette route. Il faut la remettre, protégée par le rôle ADMIN.
- **TEC-06** présente Swagger comme public, alors qu'il est désactivé en production (`SPRINGDOC_ENABLED=false`). Il faut trancher.
- **Le code 409** sert à la fois pour une transition interdite et pour un conflit de version. Le client ne peut pas savoir s'il doit relire puis réessayer, ou abandonner. Il faut un code d'erreur distinct dans le corps de la réponse.
- **NOT-01 et NOT-02** sont marqués « FOURNI » par Yowyob, mais les routes de NOT-02 sont marquées « existe », c'est-à-dire qu'elles correspondent aux notifications locales actuelles. Il faut choisir laquelle des deux fait foi.
- **AUD-02 et CNF-02 se contredisent** :
  - AUD-02 rend le journal impossible à modifier ;
  - CNF-02 prévoit l'effacement et l'anonymisation ;
  - AUD-01 enregistre dans ce journal l'auteur, son IP, etc.

  Il faut soit pseudonymiser les auteurs dans le journal, soit justifier leur conservation légale.
- **L'encadré « Déjà en place »** indique que les réservations sont « sans blocage » : ce n'est plus vrai depuis le 17/12 (blocage atomique du stock et statut `RETIREE`).

---

## 3. Règles métier incomplètes

- **Stock bloqué jusqu'à 30 jours sans réponse** : une demande au statut DEMANDÉE bloque le stock dès sa création, et sa date limite peut aller jusqu'à 30 jours. Un patient peut ainsi bloquer tout un rayon. Il faut :
  - un délai de réponse court pour l'officine (24 à 48 h), au-delà duquel la demande expire ;
  - une limite au nombre de demandes actives par patient.
- **Lien entre agrément et habilitation** : rien ne dit si une officine peut être validée (PHA-02) alors que l'habilitation de son titulaire (IDN-05) ne l'est pas encore. Rien ne dit non plus ce que devient l'officine si cette habilitation est suspendue.
- **Réservations déjà avancées** : rien n'est prévu pour une réservation EN PRÉPARATION ou PRÊTE quand l'ordonnance est annulée (ORD-04) ou quand l'officine est suspendue (PHA-02).
- **IDN-07** : un retrait de droit doit prendre effet en moins de 60 s. Tout cache du profil utilisateur doit donc expirer en moins de 60 s.

---

## 4. Écarts avec le code actuel

État au 17/12/2026, branche `feature/bloc-3-ordonnances` :

| Document | Code avant | État |
|---|---|---|
| Montants en XAF, nombres entiers | Prix en `Double` | ✅ Corrigé : colonne `INTEGER`, prix décimal refusé (400) |
| PAP-01 : 5 Mo maximum par fichier | 10 Mo | ✅ Corrigé : 5 Mo, PDF/JPG/PNG, métadonnées EXIF retirées |
| NOT-01 : pas de nom de médicament dans les notifications | Les messages de réservation contiennent le nom du médicament | ✅ Corrigé : messages neutres (numéro ou code seulement) |
| STK-04 : jamais la quantité exacte en public | `/api/pharmacies/with-stocks` renvoie les quantités | ✅ Corrigé : `indicateur` + `dateMaj` en public ; quantités pour l'officine seulement |
| 409 unique pour deux situations (§2) | Pas de code d'erreur | ✅ Corrigé : champ `code` (`CONFLIT_VERSION`, `TRANSITION_INTERDITE`…), 415 ajouté |
| TEC-04 : métriques pour l'admin (§2) | Retirées | ✅ Corrigé : `/actuator/metrics` réservé au rôle ADMIN |
| RES-04 : `POST /api/reservations/{id}/delivrer` | Retrait provisoire par `PATCH /api/reservations/{id}/statut` avec `RETIREE` | ✅ Corrigé (bloc 4) : le retrait passe par `/delivrer`, qui émet le reçu ; l'ancienne route le refuse |

**Bloc 3 complet** : le P1 est sur `feature/bloc-3-ordonnances`. Le P2 est sur `feature/bloc-3-p2` :
- **ORD-05** : correction d'une ordonnance émise par une nouvelle version liée ; l'ancienne passe à `REMPLACEE`.
- **PAP-03** : transcription d'une ordonnance papier vérifiée en ordonnance `NUMERISEE`, servie par la même interface d'engagement que le bloc 4.

Le bloc 3 n'a pas de P3.

**Bloc 7 complet** (les reçus sont branchés depuis le bloc 4), sur `feature/bloc-7-administration` :
- **ADM-01** : tableau de bord agrégé ; tout chiffre de 1 à 4 est masqué, un terme recherché n'apparaît que s'il a été cherché par au moins 5 comptes.
- **CNF-01** : export JSON du patient, relu par les cas d'usage des autres blocs avec le patient comme acteur.
- **CNF-02** : effacement à décision motivée. Accepté, il anonymise le compte en une transaction et garde ordonnances et réservations.
- **CNF-03** : exports CSV du stock et des reçus pour le titulaire, protégés contre l'injection de formules.
- **SIG-01** : signalements traités par l'officine sans qu'elle connaisse l'identité du patient.
- **Reçus** : ils passent par `RecusPort`. Le bloc 4 fournira l'implémentation, sans retoucher le bloc 7.

**Bloc 4 complet**. Le P1 d'Oceanne est fusionné (PR #27). Le P2, qu'elle a codé sur trois branches, est repris et terminé sur `feature/bloc4-p2` :
- **RES-06** : réorientation d'une réservation refusée, annulée ou expirée vers une autre officine, avec transfert de l'ordonnance. Une seule réorientation par réservation (`reorientee_vers`, migration 019), et rien n'est bloqué deux fois.
- **REG-03** : correction d'un reçu. L'ancien est annulé avec un motif et remplacé par un nouveau reçu daté du jour et lié au précédent. Seul le règlement (mode, référence) se corrige.
- **REG-04** : reçu en PDF, avec les mêmes droits que sa consultation.
- **Reçus du bloc 7** : `RecusPort` est maintenant branché sur les vrais reçus (export du patient, CSV de l'officine).

**Bloc 6 complet** sur `feature/bloc6-finalisation`, qui reprend le socle de Doba-DrXware (PR #25). Détails dans [AUDIT.md](AUDIT.md) :
- **AUD-01** : journal d'audit écrit dans la transaction de chaque action importante, avec IP, application et correlationId. L'acteur système `0` / `SYSTEM` sert pour les tâches planifiées.
- **AUD-02** : ajout seulement (déclencheurs PostgreSQL), chaîne SHA-256, vérification par `GET /api/admin/audit/verification`.
- **AUD-03** : `GET /api/audit`, filtré selon le rôle. L'admin tient lieu d'auditeur, rôle qui n'existe pas encore.
- **AUD-04** : en-tête `Idempotency-Key` sur toutes les commandes, réponses rejouées pendant 24 h.
- **AUD-05** : refus 403 et 404 sur l'objet d'un tiers, écrits dans le journal et dans les logs.
- **TEC-02** : `?tri=` commun à toutes les listes paginées.
- **TEC-03** : liens de téléchargement signés de 5 minutes, audités.
- **TEC-04** : centiles des temps de réponse dans `/actuator/metrics`.
- **TEC-05** : scripts de sauvegarde et de restauration, avec un essai de restauration documenté ([SAUVEGARDE.md](SAUVEGARDE.md)).

Restent ouverts :
- **AUD-02 et CNF-02** (§2) : `acteur_id` est pseudonymisé par l'effacement (le compte est anonymisé), mais l'IP gardée dans le journal ne peut pas être effacée sans casser la chaîne. Il faut justifier sa conservation, avec une durée, ou ne plus la collecter.
- **Rôle PostgreSQL** : en production, l'application ne devrait pas être propriétaire des tables, pour ne pas pouvoir désactiver la protection du journal.
- **Compte Yowyob** : l'effacement ne supprime pas le compte, faute de route dans le Kernel. Il le rend seulement inutilisable dans ProxyMédoc.

---

## 5. Calendrier

- **Volume** : environ 80 fonctionnalités et 110 routes en 4 semaines.
- **Chemin critique** : clé Yowyob → IDN-07 (lot A) → tous les autres lots. Les fausses implémentations prévues en semaine 1 limitent l'attente, mais le bloc 1 reste le point de passage obligé.
- **À arbitrer avec l'encadrant** : l'ordonnance électronique rédigée par un médecin (ORD-01 à ORD-05, avec le rôle médecin) est en P1. Si le temps manque, le circuit de l'ordonnance papier (PAP) peut suffire pour la recette.
