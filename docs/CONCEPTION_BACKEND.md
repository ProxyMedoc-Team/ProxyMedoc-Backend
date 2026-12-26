# ProxyMédoc : conception du backend

| | |
|---|---|
| Version | 0.1 (proposition) |
| Date | 2026-12-11 |
| Statut | **À valider** avec l'encadrant (décisions de la section 2) |
| Source | Cahier des charges 2026-2027 et les 119 remarques du relecteur (TDN) |
| Responsables par domaine | À compléter lors de la répartition (section 10) |

Ce document traduit le cahier des charges et les remarques du relecteur en **fonctionnalités
backend à coder**. Chaque décision renvoie aux remarques qu'elle traite (R001 à R119, voir
l'annexe A). La couverture des 119 remarques est contrôlée dans l'annexe B.

---

## 1. Ce que disent les remarques, en résumé

Le relecteur ne remet pas en cause l'idée de ProxyMédoc ; il reproche au cahier des charges de
**promettre plus que ce qu'il définit**. Huit exigences reviennent sans cesse :

1. **Trancher les contradictions** avant de concevoir : dossier clinique dans ou hors périmètre
   (R017, R028), stock « réel » ou « indicatif » (R015), une seule séparation par pharmacie ou trois
   familles d'espaces (R023, R084), génériques proposés ou non (R080, R118), ordonnance « signée »
   (R117).
2. **Séparer les notions confondues** : personne / rôle / habilitation / appartenance (R018, R073,
   R074) ; stock physique / bloqué / publié (R003, R051, R067) ; médicament de référence / offre
   d'une officine / lot (R038, R066) ; prescription / transmission / délivrance (R016, R030) ;
   règlement / délivrance / reçu (R053, R054).
3. **Formaliser les machines à états** : transitions, acteurs, délais, effets sur le stock et sur
   l'ordonnance ; pas de « PATCH statut » libre (R044, R069).
4. **Écrire les invariants et les tester en concurrence** : quantité délivrée + engagée ≤ quantité
   prescrite, par ligne (R034, R103) ; une seule transition gagnante (R048) ; dernière boîte
   (R111).
5. **Autoriser par objet, pas seulement par rôle** : le JWT ne suffit pas ; il faut vérifier
   l'appartenance active, le partage, l'habilitation et la révocation (R077, R033, R093).
6. **Minimiser les données de santé** : pas d'antécédents sans besoin démontré (R026), des
   notifications neutres (R057), un audit sans contenu clinique (R062), des statistiques anonymisées
   (R076).
7. **Ne pas dupliquer le Core Yowyob** : identité, organisations, rôles et notifications existent
   déjà dans le Kernel (R072, R090).
8. **Chiffrer les exigences et les tests dès maintenant** : latence p95, charge, SLO, RPO/RTO,
   tests de concurrence, d'idempotence et de restauration (R088, R105, R106, R110).

Les remarques « À VALORISER » confirment ce qu'il faut garder : le problème utilisateur réel (R002),
la distinction preuve papier / prescription (R019, R115), le stock indicatif (R043, R114), le
correlationId (R063), la confirmation serveur (R082), le test de la dernière boîte (R111) et le
positionnement d'outil de coordination (R119).

---

## 2. Décisions de périmètre proposées

> Chaque décision est une **proposition** à faire valider par l'encadrant. Tant qu'elle n'est pas
> validée, l'équipe code selon la proposition.

| # | Sujet | Décision proposée | Remarques |
|---|---|---|---|
| D1 | Dossier clinique (antécédents, consultation, diagnostic, Patient/Malade, schémas JSON cliniques) | **Retiré** de la version 1. Le profil patient est minimal : identité, contact vérifié, date de naissance facultative. Aucun diagnostic n'est saisi dans ProxyMédoc. | R017, R024, R026, R028, R029 |
| D2 | Qui prescrit | Seul un **médecin dont l'habilitation a été vérifiée** par l'administrateur (numéro d'inscription à l'Ordre, pièce justificative, date d'expiration) émet une ordonnance numérique. Infirmiers et chefs de centre : pas de prescription en v1, en attendant que les actes autorisés soient validés. | R020, R073 |
| D3 | Signature de l'ordonnance | **Signature technique** (empreinte SHA-256 du contenu + identité du prescripteur + horodatage serveur), affichée comme « prototype, sans valeur probante ». La signature à valeur légale est une perspective. | R098, R117 |
| D4 | Partage de l'ordonnance | Le patient transmet son ordonnance à **une pharmacie à la fois** (un seul partage actif). Il peut révoquer ou transférer ; le transfert révoque l'ancien partage. L'accès de la pharmacie se limite à cette ordonnance et prend fin à la révocation, à l'expiration ou à la délivrance totale. Pas de consentement global au dossier (le dossier clinique est retiré, D1). | R005, R010, R021, R027, R032, R049, R099 |
| D5 | Stock | Trois quantités par offre : **physique**, **bloquée** (réservations en cours) et **disponible** = physique − bloquée. Le public voit un **indicateur** (disponible / stock faible / rupture) **avec la date de mise à jour**, jamais la quantité exacte. Le stock affiché est indicatif ; la réservation le revérifie. | R003, R015, R039, R043, R051, R067, R107, R114, R116 |
| D6 | Référentiel médicament | Un **référentiel commun** (DCI, nom commercial, forme, dosage, voie, conditionnement, soumis à prescription, identifiant stable) distinct des **offres** des pharmacies (prix, stock). Modifications versionnées, avec source et approbation. | R038, R066, R075 |
| D7 | Génériques et alternatives | **Différé** à une version ultérieure. Aucune substitution automatique, jamais. Le référentiel (D6) prépare le terrain. | R014, R080, R118 |
| D8 | Contrôle d'âge et règles cliniques | **Retiré** comme contrôle automatique bloquant. Le référentiel peut porter une mention de restriction, affichée au pharmacien, qui décide. | R050 |
| D9 | Règlement et reçu | Pas de paiement en ligne. Le **règlement** est enregistré par la pharmacie au retrait (montant, mode, référence, encaissé par). Le **reçu** est émis à la délivrance, il est immuable, et il y a **un seul reçu actif par délivrance** ; une correction annule et remplace (chaîne de reçus). | R052, R053, R054, R056, R112 |
| D10 | Devises | **XAF uniquement** en v1. Montants en entiers (le XAF n'a pas de centimes). Interdiction de sommer des devises différentes. | R055 |
| D11 | Personnel d'officine | Comptes **personnels** invités par le pharmacien titulaire (service employés du Kernel). Deux rôles : **titulaire** (valide les ordonnances, délivre, gère les droits) et **préparateur** (prépare, met à jour le stock). Les **codes de session partagés sont retirés** : chaque action est attribuée à un compte personnel. | R074, R094, R095 |
| D12 | Espaces (tenants) | Plateforme = tenant ProxyMédoc du Kernel ; **pharmacie = organisation Kernel** ; structure de soins = organisation Kernel facultative (rattachement d'un médecin). Les propriétaires des données sont définis en section 4. | R023, R072, R083, R084 |
| D13 | Hors ligne | Lecture en cache côté frontend. Côté backend : **idempotence** de toutes les commandes (`Idempotency-Key`) et **verrou optimiste** (`version`). Commandes autorisées hors ligne puis rejouées : demande de réservation, transmission d'ordonnance, message, brouillon de prescription. Interdites hors ligne : émission de prescription, délivrance, règlement. | R078, R081, R082, R113 |
| D14 | Messagerie patient–pharmacie | **Conservée, en priorité basse** : texte seul, liée à une réservation, ouverte aux seuls participants, fermée 30 jours après la clôture de la réservation. | R061 |
| D15 | Signalement d'erreur par le patient | **Ajouté** (priorité basse) : prix ou stock erroné, pharmacie fermée ; traité par l'officine sans révéler l'identité du patient. | R108 |
| D16 | Exports | Le patient exporte ses propres données ; la pharmacie exporte son stock et ses reçus (CSV) ; reçu en PDF. **Aucun export global clinique.** | R087 |
| D17 | Cadre réglementaire | Tant que les textes applicables ne sont pas documentés et validés par des professionnels, la plateforme ne fonctionne qu'avec des **données synthétiques**. | R104, R119 |

### 2.1 Modifications à reporter dans le cahier des charges

**À retirer**

- F-PAT-002 (antécédents, médecin traitant) et F-PAT-004 (consultation, diagnostic, schémas JSON
  cliniques) : D1.
- Le modèle Patient/Malade et la phrase « pose un diagnostic » du scénario 1 : D1.
- F-ADM-004 pour la partie « schémas JSON cliniques » : D1.
- La vérification automatique de l'âge (§6.4, §9.2.4) : D8.
- « Proposer des génériques » des objectifs 2, de §4.1 et du scénario 3 : D7.
- Les codes de session temporaires partagés (§9.1.3, F-ADM-003) : D11.
- Les huit devises de F-PAY-004 : D10.
- Les affirmations absolues : « stock réel » (objectif 3), « aucune trace » (§2.2), « accès continu »
  (§10.2) (R012, R015).

**À modifier**

- §1.2 et tableau 1 : garder l'analogie réseau à titre pédagogique, mais préciser qu'un code
  d'ordonnance est un identifiant métier (ni une adresse, ni une preuve, ni une autorisation) et
  qu'un reçu est une preuve métier, pas un accusé de réception TCP (R004, R006, R007, R008).
- Figures 1 et 2 : à redessiner en **diagrammes de séquence**, avec erreurs et délais (R009 ; voir
  section 6).
- F-ORD-001 : séparer brouillon, émission et transmission ; signature technique (D3) ; lignes
  structurées (R016, R031).
- F-ORD-002 : un seul partage actif, révocable et transférable (D4, R032).
- F-ORD-004/005 : statut calculé par ligne, annulation du seul reliquat (R034, R035).
- F-ORD-006 : la photo reste une **pièce justificative** vérifiée ; elle ne devient jamais une
  prescription signée (R019, R036, R079).
- F-RES-001 à 005 : nouvelle machine à états (section 5.3), blocage atomique, réorientation =
  nouvelle demande (R044 à R049).
- F-PAY-001 à 003 : règlement, délivrance et reçu séparés (D9).
- F-PHA-002 : mouvements de stock tracés, aucune saisie directe de la quantité (R067).
- F-PHA-003 : horaires récurrents, exceptions et gardes datées (R068).
- F-ADM-003 : personne / appartenance / rôle / habilitation séparés (D11, R018, R073).
- §6 et §8.1 : harmoniser le modèle d'espaces (D12).
- §8.2 : PostgreSQL. Les champs structurants (lignes, quantités, statuts, dates) sont en colonnes
  contraintes ; JSONB est réservé aux extensions versionnées (R085). PostGIS est facultatif pour le
  pilote (calcul de distance en SQL possible).
- §9.1 : déléguer mots de passe, OTP, MFA et limitation des tentatives au Kernel (R090, R091) ;
  définir la révocation effective (R092).
- §10 et §11 : objectifs chiffrés et tests (section 9).

**À ajouter**

- Un référentiel médicament versionné (D6).
- L'habilitation des professionnels et l'agrément des officines, avec expiration (R073).
- Le personnel d'officine et ses deux rôles (D11).
- Les machines à états et les invariants (section 5).
- La matrice d'autorisation par objet (section 7).
- L'idempotence et le verrou optimiste (D13).
- Le signalement d'erreur (D15).
- Les droits du patient sur ses données : export, demande d'effacement avec décision motivée,
  durées de conservation (R100).
- Un test de restauration des sauvegardes (R102).
- La liste des livrables de conception : modèle métier, machines à états, matrice d'autorisation,
  OpenAPI, analyse des menaces, protocole et PV de recette, guide de restauration (R109).
- Les indicateurs de recette du vrai problème : déplacements évités, temps de recherche, part des
  demandes satisfaites, mesurés auprès d'officines pilotes sans statistiques inventées (R002, R011).

---

## 3. Modèle métier

### 3.1 Acteurs et identité

| Concept | Définition | Où il vit |
|---|---|---|
| **Compte** | Une personne qui se connecte (e-mail ou téléphone vérifié par OTP) | Kernel AUTH |
| **Profil patient** | Identité minimale : nom, prénom, date de naissance facultative, contact vérifié. Le contact vérifié ne prouve pas l'identité civile (R025, R089). | ProxyMédoc |
| **Habilitation** | Qualification d'un compte : médecin prescripteur ou pharmacien titulaire. Pièces, numéro d'ordre, statut (demandée, validée, rejetée, suspendue, expirée), date d'expiration. | ProxyMédoc (pièces : Kernel FILE) |
| **Organisation** | Pharmacie (ou structure de soins) | Kernel ORGANIZATION |
| **Agrément d'officine** | Statut de la pharmacie : en attente, validée, rejetée, suspendue, fermée | Kernel (approve/reject/suspend) + motif ProxyMédoc |
| **Appartenance** | Lien compte ↔ organisation, avec un rôle : titulaire ou préparateur ; active ou retirée | Kernel (employés, rôles) |
| **Administrateur** | Gère comptes, espaces, agréments et référentiel ; **aucun accès au contenu des ordonnances** | Kernel (rôle plateforme) |
| **Auditeur** | Lit le journal d'audit filtré, sans contenu clinique (R064) | Rôle ProxyMédoc |

Une même personne peut être patient et préparateur : l'autorisation dépend du **contexte actif**
(espace sélectionné), pas de la personne (R071).

### 3.2 Médicaments, offres, stock

| Concept | Contenu |
|---|---|
| **Produit de référence** | Identifiant stable, DCI, nom commercial, forme, dosage, voie, conditionnement (unité de délivrance), soumis à prescription, mention de restriction. Versionné : source, version, approbateur, date d'effet (R075). |
| **Offre** | Une pharmacie propose un produit de référence : prix XAF, date du prix, publiée ou non, délivrable ou non (R116). Retirer une offre ne supprime rien : elle est désactivée (R066). |
| **Stock d'une offre** | `physique`, `bloque`, `disponible = physique − bloque`, `seuil_alerte`, `mis_a_jour_le`. |
| **Mouvement de stock** | Entrée, sortie de délivrance, ajustement, inventaire ; quantité signée, motif, auteur, date. Le stock physique est la somme des mouvements (R067). Les lots et dates de péremption sont différés. |

### 3.3 Ordonnances

| Concept | Contenu |
|---|---|
| **Prescription** | Émise par un médecin habilité, pour un patient. Identifiant opaque (UUID) + **code d'affichage** `ORD-AAAA-NNNNNN` (non secret, ne donne aucun droit : R004, R031). Dates d'émission et d'expiration, notes, empreinte, version, lien vers la version remplacée (R037). |
| **Ligne de prescription** | Produit de référence, posologie, durée, **quantité prescrite et unité**. Quantités délivrées et engagées calculées (R031, R034). |
| **Partage** | Prescription → une pharmacie, accordé par le patient (ou par le médecin à la demande du patient), avec date de début, de fin et de révocation (D4). |
| **Pièce justificative papier** | Image ou scan déposé par le patient : fichier original privé, empreinte, provenance, résultat de vérification, vérificateur, suspicion de doublon (R036, R079). |
| **Transcription** | Saisie des lignes d'une ordonnance papier par le pharmacien titulaire, marquée « numérisée », liée à la pièce. Ce n'est **jamais** une prescription signée (R019, R115). |

### 3.4 Réservation, délivrance, règlement

| Concept | Contenu |
|---|---|
| **Réservation** | Un patient, une pharmacie, des lignes, une ordonnance liée si nécessaire, une date limite de retrait, un statut, une `version`, `mis_a_jour_le` (R047). |
| **Ligne de réservation** | Offre, quantité demandée, quantité bloquée, ligne de prescription liée éventuelle. |
| **Code de retrait** | Secret aléatoire à usage unique, montré au patient ; il ne remplace pas les contrôles à la délivrance (R070). |
| **Délivrance** | Acte du pharmacien, par ligne et par quantité ; diminue physique et bloqué dans la même transaction et met à jour le reliquat de l'ordonnance (R051). Partielle possible. |
| **Règlement** | Montant XAF, mode (espèces, Mobile Money, Orange Money, autre), référence, encaissé par, date (R052). |
| **Reçu** | Document immuable émis à la délivrance : numéro, lignes, montant, pharmacie, date, code d'ordonnance, règlement. Statut actif ou annulé, avec lien vers le reçu de remplacement (D9). |

### 3.5 Autres

Notification, alerte de disponibilité, conversation, signalement, événement d'audit (sections 8.6
à 8.9).

---

## 4. Architecture et propriété des données

Monolithe modulaire (le squelette DevStarter hexagonal actuel) : un module par domaine, chacun
propriétaire de ses tables. Les modules communiquent par leurs ports (`application/port/in`),
jamais en lisant directement les tables d'un autre (R083).

| Données | Propriétaire | Tenant | Accès inter-espaces autorisé |
|---|---|---|---|
| Comptes, organisations, appartenances, rôles | Kernel | — | Via API Kernel |
| Profil patient | Module Identité | Plateforme | Patient lui-même ; pharmacie : nom et téléphone pour une réservation ou un partage actif |
| Habilitations | Module Identité | Plateforme | Administrateur ; l'intéressé |
| Référentiel médicament | Module Référentiel | Plateforme | Lecture publique |
| Offres, stock, mouvements | Module Stock | Pharmacie | Projection publique (indicateur, prix daté) ; le détail reste privé à l'officine |
| Prescriptions, lignes | Module Ordonnances | Plateforme | Prescripteur, patient, pharmacie avec partage actif |
| Pièces papier, transcriptions | Module Ordonnances | Plateforme | Patient, pharmacie destinataire |
| Réservations, délivrances, règlements, reçus | Module Réservation | Pharmacie | Patient concerné |
| Notifications | Kernel NOTIFICATION (+ table locale de rattrapage) | Destinataire | — |
| Journal d'audit | Module Audit | Plateforme | Filtré par rôle (section 8.8) |

Chaque table métier d'un tenant pharmacie porte `pharmacie_id` ; chaque requête d'un membre
d'officine est filtrée par l'appartenance active du contexte (R007, R093).

---

## 5. Machines à états et invariants

Chaque transition est une **commande dédiée** (endpoint explicite), pas une modification libre
du statut (R069). Une transition invalide renvoie 409.

### 5.1 Prescription

```
BROUILLON --émettre--> EMISE --(statut calculé)--> PARTIELLEMENT_DELIVREE --> TOTALEMENT_DELIVREE
    |                    |                                |
    supprimer            +--annuler reliquat--> ANNULEE <-+    (prescripteur seul)
                         +--date dépassée-----> EXPIREE   <-+  (système)
                         +--corriger----------> REMPLACEE   (nouvelle version liée, prescripteur)
```

- Le brouillon est modifiable ; **le verrouillage a lieu à l'émission** (R016).
- `PARTIELLEMENT_DELIVREE` et `TOTALEMENT_DELIVREE` sont **calculés** à partir des délivrances par
  ligne, jamais saisis (R034).
- Annuler n'efface aucune délivrance : seul le reliquat devient indisponible ; les réservations
  ouvertes sur l'ordonnance sont libérées et notifiées (R022, R035).
- Annulation, délivrance et expiration sont sérialisées par un verrou sur la prescription (R035,
  R048).
- Une correction crée une nouvelle version et passe l'ancienne à `REMPLACEE`, sans réécrire
  l'historique. Elle est refusée si une délivrance a déjà eu lieu ; on annule alors le reliquat et
  on émet une nouvelle prescription (R037).

### 5.2 Partage

`ACTIF → REVOQUE` (patient) · `ACTIF → TERMINE` (expiration, délivrance totale, annulation de la
prescription). Un seul `ACTIF` par prescription. Le transfert révoque l'ancien partage et en crée
un nouveau dans la même transaction. Il est refusé si une réservation ouverte bloque des quantités
chez l'ancienne pharmacie, qu'il faut d'abord annuler (R032, R049).

### 5.3 Réservation

```
DEMANDEE --accepter--> ACCEPTEE --préparer--> EN_PREPARATION --marquer prête--> PRETE --délivrer--> DELIVREE
   |                      |                        |                              |
   +--refuser (motif)--> REFUSEE                   |                              +--délivrer partiellement--> DELIVREE (avec reliquat libéré)
   +--annuler (patient)--> ANNULEE <---------------+ (patient : seulement avant EN_PREPARATION)
   +--délai dépassé------> EXPIREE <-- ACCEPTEE / EN_PREPARATION / PRETE (système)
```

| Commande | Acteur | Depuis | Effets |
|---|---|---|---|
| Créer | Patient | — | Dans **une transaction** : contrôle disponible ≥ demandé pour chaque ligne, contrôle du reliquat d'ordonnance si le produit est soumis à prescription (partage actif vers cette pharmacie obligatoire), **blocage immédiat** (`bloque += q`). Le blocage est acquis à la création (R045). |
| Accepter | Titulaire ou préparateur | DEMANDEE | Fixe la date limite de retrait, inférieure ou égale au maximum choisi par le patient à la création (pas d'aller-retour, R046). Génère le code de retrait. |
| Refuser | Titulaire ou préparateur | DEMANDEE | Motif obligatoire ; libère le blocage. |
| Préparer | Titulaire ou préparateur | ACCEPTEE | — |
| Marquer prête | Titulaire ou préparateur | EN_PREPARATION | Notifie le patient. |
| Délivrer | **Titulaire** | PRETE | Revérifie : code de retrait, habilitation, prescription non annulée et non expirée, reliquat, quantités (R070). Diminue physique et bloqué, crée la délivrance et met à jour le reliquat. Si la délivrance est partielle, libère le non-délivré. Émet le reçu. |
| Annuler | Patient | DEMANDEE, ACCEPTEE | Libère le blocage. |
| Expirer | Système (tâche planifiée) | ACCEPTEE, EN_PREPARATION, PRETE | Libère le blocage ; notifie. |
| Réorienter | Patient | REFUSEE, ANNULEE, EXPIREE | Crée une **nouvelle** demande vers une autre pharmacie ; transfère le partage d'ordonnance (R049). |

Une réservation n'a **qu'un seul retrait** (R044). Ce qui n'a pas été délivré est libéré, et le
patient peut faire une nouvelle demande pour le reliquat.

### 5.4 Reçu et règlement

Reçu : `ACTIF → ANNULE` (avec motif et lien vers le reçu de remplacement). Règlement : `ENREGISTRE →
ANNULE`. Le document reçu n'est jamais modifié ; l'annulation est un événement (R054, R056).

### 5.5 Habilitation et agrément

`DEMANDEE → VALIDEE → SUSPENDUE ⇄ VALIDEE`, `DEMANDEE → REJETEE` (motif), `VALIDEE → EXPIREE`
(date). Une habilitation suspendue ou expirée bloque immédiatement les nouvelles émissions et
délivrances ; les ordonnances déjà émises restent valides jusqu'à décision de l'administrateur
(R073).

### 5.6 Invariants (à tester automatiquement)

| # | Invariant | Remarques |
|---|---|---|
| I1 | `0 ≤ bloque ≤ physique` pour toute offre ; jamais de quantité négative | R051, R067 |
| I2 | Pour toute ligne de prescription : `délivré + engagé ≤ prescrit`, même avec plusieurs pharmacies | R034, R103 |
| I3 | Une seule transition gagnante par réservation (verrou optimiste `version`) | R048 |
| I4 | Deux réservations simultanées sur la dernière boîte : **une seule** est acceptée | R111 |
| I5 | Au plus un partage actif par prescription | R032 |
| I6 | Au plus un reçu actif par délivrance | R056, R112 |
| I7 | Une commande rejouée avec la même `Idempotency-Key` ne produit qu'un seul effet | R063, R081 |
| I8 | Une prescription émise n'est jamais modifiée ; une délivrance n'est jamais supprimée | R016, R035 |
| I9 | Tout changement d'état sensible produit un événement d'audit dans la même transaction | R101 |

---

## 6. Diagrammes de séquence à produire

À dessiner (PlantUML ou Mermaid dans `docs/`), avec les cas d'erreur et les délais (R009, R078) :

1. Recherche : requête → réponse **datée** (indicateur + `mis_a_jour_le`) ; géolocalisation
   refusée → choix du quartier.
2. Réservation : création avec blocage atomique → acceptation ou refus → préparation → retrait ;
   variantes : stock changé entre la recherche et la demande, expiration, annulation, perte de
   connexion avant ou après validation.
3. Ordonnance numérique : brouillon → émission → partage → réservation → délivrance partielle →
   reçu ; variantes : annulation du reliquat, expiration, transfert.
4. Ordonnance papier : dépôt → vérification (conforme / non conforme / non vérifiable) →
   transcription → réservation.
5. Hors ligne : action mise en file → rejeu avec la même clé d'idempotence → réponse perdue après
   validation → état « à corriger » (R082, R113).

---

## 7. Matrice d'autorisation par objet

Le rôle porté par le jeton est **nécessaire mais pas suffisant** (R077). Chaque accès vérifie
aussi la relation avec l'objet.

| Objet / action | Patient | Médecin habilité | Préparateur | Titulaire | Admin | Auditeur |
|---|---|---|---|---|---|---|
| Profil patient | le sien | — | nom et tél. si réservation ou partage actif | idem | gestion du compte, pas de contenu de santé | — |
| Prescription : lire | les siennes | celles qu'il a émises | — | partagées et actives vers son officine | **non** | **non** |
| Prescription : émettre, annuler, corriger | — | les siennes | — | — | — | — |
| Partage : créer, révoquer, transférer | les siens | à la demande du patient | — | — | — | — |
| Pièce papier : déposer | ✓ | — | — | — | — | — |
| Pièce papier : vérifier, transcrire | — | — | — | destinataire | — | — |
| Offre, stock : modifier | — | — | son officine | son officine | — | — |
| Offre : projection publique | ✓ (sans compte aussi) | ✓ | ✓ | ✓ | ✓ | — |
| Réservation : créer, annuler, réorienter | les siennes | — | — | — | — | — |
| Réservation : accepter, refuser, préparer | — | — | son officine | son officine | — | — |
| Délivrer, enregistrer un règlement | — | — | — | son officine | — | — |
| Reçu : lire | les siens | — | son officine | son officine | — | — |
| Reçu : annuler et remplacer | — | — | — | son officine | — | — |
| Personnel : inviter, retirer, rôles | — | — | — | son officine | ✓ | — |
| Agrément officine, habilitation pro | demande | demande | — | demande | décision | — |
| Référentiel médicament | lecture | lecture | lecture | proposer | publier après approbation | — |
| Journal d'audit | ses actions | ses actions | — | son officine | métadonnées globales | métadonnées globales |
| Statistiques | — | — | — | son officine | agrégées anonymisées | — |

Règles d'implémentation :

- L'appartenance active et l'habilitation sont relues à chaque commande sensible (émettre,
  délivrer, gérer le personnel). Délai maximal de prise en compte d'un retrait de droit : **60
  secondes** (cache court), avec un JWT d'accès de 15 minutes (R092).
- Accès à l'objet d'un tiers : **404** (pour ne pas révéler son existence), journalisé (R033).
- Tests : chaque ligne de cette matrice devient un test d'API (section 9).

---

## 8. Fonctionnalités backend à coder

Priorités : **P1** = socle obligatoire pour la recette ; **P2** = attendu par le cahier des
charges ; **P3** = si le temps le permet. Colonne « Existant » : état dans le backend porté.

### 8.1 Module Identité, acteurs et autorisations (IDN)

| ID | Fonctionnalité | Prio | Kernel | Existant |
|---|---|---|---|---|
| IDN-01 | Inscription patient avec vérification du contact par OTP | P1 | auth/sign-up, otp, email/phone-verification | Partiel (pas d'OTP) |
| IDN-02 | Connexion, rafraîchissement, déconnexion | P1 | auth/login, refresh, logout | Connexion seulement |
| IDN-03 | Profil patient minimal : lecture, modification | P1 | — | Partiel |
| IDN-04 | Demande d'habilitation (médecin, pharmacien titulaire) avec pièces | P1 | FILE | Non |
| IDN-05 | Validation, rejet motivé, suspension, expiration des habilitations | P1 | — | Non |
| IDN-06 | Personnel d'officine : inviter, rôle titulaire/préparateur, retirer | P2 | employees/invite, roles | Non |
| IDN-07 | Garde d'autorisation par objet (appartenance active, partage, habilitation), réutilisée par tous les modules | P1 | memberships | Partiel (rôle seul) |
| IDN-08 | Sélection du contexte actif (patient ou membre de telle officine) | P2 | select-context | Non |

### 8.2 Module Pharmacies (PHA)

| ID | Fonctionnalité | Prio | Kernel | Existant |
|---|---|---|---|---|
| PHA-01 | Inscription d'une officine (agrément, registre de commerce, position au Cameroun) | P1 | organizations | Oui (à rebrancher sur le Kernel) |
| PHA-02 | Validation, rejet motivé, suspension, réouverture | P1 | approve/reject/suspend/reopen | Oui (local) |
| PHA-03 | Profil de l'officine : adresse, contacts, photos, modes de retrait | P1 | — | Oui, sauf modes de retrait |
| PHA-04 | Horaires récurrents, exceptions, gardes datées (validées par l'admin) ; calcul « ouverte / fermée / de garde » | P2 | opening-hours | Texte libre seulement |

### 8.3 Module Référentiel médicament (REF)

| ID | Fonctionnalité | Prio | Existant |
|---|---|---|---|
| REF-01 | Produits de référence (DCI, nom commercial, forme, dosage, voie, conditionnement, prescription obligatoire, restriction) | P1 | Non (le médicament appartient à une pharmacie) |
| REF-02 | Versionnement : proposition, approbation, date d'effet, source | P2 | Non |
| REF-03 | Recherche dans le référentiel, homonymes et ambiguïtés | P1 | Partiel (suggestions) |
| REF-04 | Jeu de données initial synthétique (D17) | P1 | Partiel (données de démo) |

### 8.4 Module Offres et stock (STK)

| ID | Fonctionnalité | Prio | Existant |
|---|---|---|---|
| STK-01 | Offre d'une officine sur un produit de référence : prix XAF daté, publiée, délivrable | P1 | Partiel |
| STK-02 | Stock physique / bloqué / disponible ; mouvements (entrée, ajustement, inventaire, sortie) ; aucune saisie directe | P1 | Non (une seule quantité) |
| STK-03 | Seuil d'alerte → notification au personnel de l'officine uniquement | P2 | Seuil stocké, pas de notification |
| STK-04 | Projection publique : indicateur + prix + date de mise à jour | P1 | Non (quantité exacte exposée) |
| STK-05 | Retrait d'une offre par désactivation, sans perte d'historique | P1 | Partiel |

### 8.5 Module Recherche (REC)

| ID | Fonctionnalité | Prio | Existant |
|---|---|---|---|
| REC-01 | Recherche par nom commercial ou DCI parmi les offres publiées des officines validées | P1 | Oui (sur le nom) |
| REC-02 | Tri par distance, par prix, ou combiné (valeurs normalisées, même devise) ; rayon, pagination, départage stable ; distance à vol d'oiseau ou par la route indiquée ; géolocalisation refusée → quartier | P1 | Partiel (pas de rayon ni de pagination) |
| REC-03 | Couverture d'ordonnance : officines couvrant toutes les lignes (indicatif, quantité et unité) | P2 | Non |
| REC-04 | Itinéraire | P1 | Oui |
| REC-05 | Alternatives informatives | Différé (D7) | — |

### 8.6 Module Ordonnances (ORD, PAR, PAP)

| ID | Fonctionnalité | Prio | Existant |
|---|---|---|---|
| ORD-01 | Brouillon de prescription et ses lignes | P1 | Non |
| ORD-02 | Émission : verrouillage, code d'affichage, empreinte, signature technique (D3) | P1 | Non |
| ORD-03 | Consultation paginée selon l'acteur (patient, prescripteur, officine avec partage actif) ; recherche par code réservée aux ayants droit | P1 | Non |
| ORD-04 | Annulation du reliquat par le prescripteur ; libération des réservations | P1 | Non |
| ORD-05 | Correction par nouvelle version liée | P2 | Non |
| ORD-06 | Expiration automatique | P1 | Non |
| ORD-07 | Statut calculé par ligne (invariant I2) | P1 | Non |
| PAR-01 | Transmission à une officine (un seul partage actif) | P1 | Non |
| PAR-02 | Révocation et transfert | P1 | Non |
| PAR-03 | Fin d'accès automatique | P1 | Non |
| PAP-01 | Dépôt d'une ordonnance papier : stockage privé, empreinte, contrôle du type réel, 5 Mo max, suppression des métadonnées EXIF | P1 | Partiel (dépôt, contrôle du type, 10 Mo) |
| PAP-02 | Vérification par le titulaire : conforme / non conforme / non vérifiable, suspicion de doublon par empreinte | P1 | Partiel (statuts) |
| PAP-03 | Transcription « numérisée » en lignes | P2 | Non |

### 8.7 Module Réservation, délivrance, règlement (RES, REG)

| ID | Fonctionnalité | Prio | Existant |
|---|---|---|---|
| RES-01 | Demande multi-lignes pour une officine, avec blocage atomique et contrôle du reliquat d'ordonnance | P1 | Partiel (une ligne, sans blocage) |
| RES-02 | Accepter avec date limite, refuser avec motif | P1 | Partiel |
| RES-03 | Préparer, marquer prête | P1 | Non |
| RES-04 | Délivrer (code de retrait, contrôles, partielle possible) | P1 | Non |
| RES-05 | Annulation patient, expiration automatique, libération unique | P1 | Partiel |
| RES-06 | Réorientation vers une autre officine | P2 | Non |
| RES-07 | Suivi : statut, version, date de mise à jour, historique des transitions | P1 | Partiel |
| REG-01 | Enregistrer le règlement en officine | P1 | Non |
| REG-02 | Reçu émis à la délivrance, immuable, numéroté | P1 | Non |
| REG-03 | Annulation et remplacement du reçu (chaîne) | P2 | Non |
| REG-04 | Reçu en PDF | P2 | Non |

### 8.8 Module Notifications, alertes, messagerie (NOT, MSG)

| ID | Fonctionnalité | Prio | Kernel | Existant |
|---|---|---|---|---|
| NOT-01 | Catalogue des événements → destinataires autorisés → message **neutre** (sans nom de médicament ni diagnostic) | P1 | notifications/deliveries | Partiel (messages non neutres) |
| NOT-02 | Boîte de réception paginée, filtre non lues, compteur, marquage idempotent | P1 | inbox, markRead | Partiel |
| NOT-03 | Temps réel (WebSocket ou SSE) avec rattrapage par lecture de l'état durable | P2 | realtime/tickets | Non |
| NOT-04 | Alerte de disponibilité : produit exact, zone, durée de 30 jours, déduplication, déclenchée au passage de 0 à disponible, une seule notification, aucune réservation automatique | P2 | — | Non |
| MSG-01 | Conversation liée à une réservation (D14) | P3 | — | Non |

Événements minimaux : nouvelle demande (officine), demande acceptée / refusée / prête / expirée
(patient), ordonnance partagée (officine), ordonnance délivrée (prescripteur : « délivrée »
seulement, R057), stock sous le seuil (officine), habilitation ou agrément décidé (intéressé),
alerte de disponibilité (patient).

**Mise en œuvre (décembre 2026).**

- Les événements sont enregistrés dans la transaction de l'action (table `evenement_sortant`, outbox),
  puis distribués après validation (recommandation 8 de la revue) ; catalogue unique dans
  `domain/model/evenement/Evenements.java`, textes dans `MessagesNeutres`.
- Notifications : le Kernel fait foi quand `NOTIFICATIONS_KERNEL_ENABLED=true` ; sinon, table locale
  (développement, et en attendant la clé).
- **Contrat Kernel à vérifier (préalable à l'activation).** `GET /api/kernel/openapi` répond 401 sans
  clé : les corps de `POST /api/notifications/deliveries`, `GET /inbox`, `POST /inbox/{id}/read` et
  `POST /api/realtime/tickets` sont supposés (voir `KernelNotificationsAdapter`). À relever avec la
  clé : identifiant du destinataire (a priori le `sub` du compte), pagination et filtre « non lues »
  de la boîte, compteur, jeton de l'utilisateur ou clé de l'application pour lire la boîte, clé
  d'idempotence du dépôt.
- Temps réel : SSE local (`/api/notifications/flux`, une instance) ; `realtime/tickets` reste une
  alternative.
- MSG-01 : la fermeture à 30 jours utilise provisoirement la date limite de retrait, faute de date
  de clôture sur la réservation (à reprendre avec le nouveau modèle du bloc 4).

### 8.9 Module Audit et traçabilité (AUD)

| ID | Fonctionnalité | Prio | Existant |
|---|---|---|---|
| AUD-01 | Journal en ajout seul, écrit **dans la même transaction** que l'action : acteur, contexte, objet, action, ancien et nouveau statut, IP, client, `correlationId`, `operationId`. **Liste blanche** de métadonnées : aucun contenu clinique | P1 | Non |
| AUD-02 | Protection : droits PostgreSQL (`INSERT` seul pour l'application), chaînage par empreinte, vérification d'intégrité | P2 | Non |
| AUD-03 | Consultation filtrée (acteur, objet, période) selon le rôle (section 7) ; rôle auditeur | P2 | Non |
| AUD-04 | Idempotence des commandes (`Idempotency-Key`, rejeu → même réponse) | P1 | Non |
| AUD-05 | Journalisation des refus d'accès | P1 | Non |

### 8.10 Administration, conformité, signalements (ADM, CNF, SIG)

| ID | Fonctionnalité | Prio | Existant |
|---|---|---|---|
| ADM-01 | Tableau de bord agrégé anonymisé (seuil : aucun chiffre sous 5 personnes ; pas de détail des recherches rares) | P2 | Partiel (statistiques simples) |
| CNF-01 | Export de ses données par le patient | P3 | Non |
| CNF-02 | Demande d'effacement : décision motivée, conservation obligatoire, anonymisation | P3 | Non |
| CNF-03 | Exports CSV de l'officine (stock, reçus) | P3 | Non |
| SIG-01 | Signalement d'erreur par un patient, traité par l'officine | P3 | Non |

### 8.11 Transverse (TEC)

| ID | Fonctionnalité | Prio |
|---|---|---|
| TEC-01 | Verrou optimiste `version` sur les agrégats ; 409 en cas de conflit | P1 |
| TEC-02 | Pagination et tri normalisés sur toutes les listes | P1 |
| TEC-03 | Fichiers privés (Kernel FILE ou stockage privé), liens de téléchargement à durée limitée, journalisés | P1 |
| TEC-04 | Observabilité : santé, métriques (latence p95, erreurs), journaux structurés sans secret | P2 |
| TEC-05 | Sauvegarde quotidienne + **test de restauration** documenté et réconciliation | P2 |
| TEC-06 | OpenAPI à jour (springdoc) et collection Postman par module | P1 |

---

## 9. Exigences chiffrées et tests (proposition)

| Exigence | Cible proposée | Mesure |
|---|---|---|
| Recherche | p95 < 1 s côté API | 50 officines, 2 000 offres, 50 utilisateurs simultanés, cache froid et chaud, réseau 3G simulé |
| Commandes (réservation, délivrance) | p95 < 1,5 s | Même jeu de données |
| Notification | Reçue en moins de 5 s (p95) si le client est connecté | L'état durable fait foi ; rattrapage à la reconnexion |
| Disponibilité du pilote | 99 % par mois | Hors connectivité de l'utilisateur (R106) |
| Sauvegardes | RPO 24 h, RTO 4 h | Restauration testée au moins une fois avant la recette |
| Retrait de droit | Effectif en moins de 60 s | Test : retirer un préparateur puis tenter une modification du stock |

Tests automatisés obligatoires (R110) :

- **Concurrence** : dernière boîte (I4) ; deux officines délivrent la même ligne d'ordonnance (I2) ;
  expiration, annulation et délivrance simultanées (I3).
- **Idempotence** : même commande rejouée, réponse perdue après validation (I7).
- **Droits par objet** : une ligne de la matrice = un test, y compris l'accès direct à un
  identifiant appartenant à un tiers et l'énumération de codes.
- **Machines à états** : toutes les transitions interdites renvoient 409.
- **Fichiers** : type invalide, plus de 5 Mo, faux PDF.
- **Reprise** : restauration de sauvegarde puis contrôle des invariants.

---

## 10. Proposition de répartition (5 personnes)

Découpage par domaine, chacun propriétaire de ses tables et de ses ports. Les dépendances sont
gérées par des **interfaces définies en semaine 1** (ports `application/port/in` avec des
implémentations simulées), pour que personne n'attende personne.

| Lot | Contenu | Fonctionnalités | Dépend de |
|---|---|---|---|
| **A. Identité et autorisations** | Intégration Kernel (auth, organisations, employés, rôles), habilitations, agrément des officines, garde d'autorisation par objet, contexte actif | IDN-01 à 08, PHA-01, PHA-02 | Clé Kernel |
| **B. Catalogue, stock et recherche** | Référentiel, offres, stock et mouvements, projection publique, recherche, couverture d'ordonnance, horaires et gardes | REF-*, STK-*, REC-*, PHA-03, PHA-04 | A (garde) |
| **C. Ordonnances** | Prescriptions, lignes, émission, partage, papier, transcription, statut par ligne | ORD-*, PAR-*, PAP-* | A, B (référentiel) |
| **D. Réservation et délivrance** | Machine à états, blocage atomique, délivrance, règlement, reçus, PDF | RES-*, REG-* | B (stock), C (reliquat) |
| **E. Transverse** | Notifications, temps réel, alertes, audit, idempotence, verrou optimiste, statistiques, conformité, signalements, tests de concurrence et de charge | NOT-*, MSG-01, AUD-*, ADM-01, CNF-*, SIG-01, TEC-* | Tous (fournit les briques) |

**Variante à 4 personnes** : le lot E est réparti. A prend l'audit et l'idempotence (AUD-*,
TEC-01) ; D prend les notifications et les alertes (NOT-*) ; les P3 (MSG, CNF, SIG) sont différés.

Ordre conseillé :

1. **Semaine 1** : validation des décisions de la section 2 ; contrats d'API (OpenAPI) et ports de
   chaque module ; schéma de base ; briques transverses (audit, idempotence, garde d'autorisation).
2. **Semaines 2-3** : les P1 de chaque lot, avec leurs tests.
3. **Semaine 4** : intégration bout en bout (scénarios 1 à 3), tests de concurrence.
4. **Ensuite** : les P2, puis les P3.

---

## 11. Questions à poser à l'encadrant

1. Valide-t-il le retrait du dossier clinique (D1) et du contrôle d'âge automatique (D8) ?
2. Une signature technique sans valeur probante est-elle acceptable pour la recette (D3) ?
3. Les alternatives et génériques peuvent-ils être différés (D7) ?
4. Quelles officines ou quels patients pilotes peuvent fournir les mesures du problème réel (R002,
   R011) ? Sinon, la recette se fait sur données synthétiques (D17).
5. Quels textes réglementaires camerounais doivent être cités, et qui les valide (R104) ?
6. Calendrier : date de la recette, pour caler les P1 et les P2.

---

## Annexe A. Les 119 remarques

Les remarques complètes sont dans le PDF annoté (commentaires du relecteur « TDN »). Gravité :
C = critique, M = majeur, Q = clarification, V = à valoriser. Page = numéro imprimé sur la page du
cahier des charges.

| Id | Page | Gravité | Résumé |
|---|---|---|---|
| R001 | Titre | Q | Version, date, statut de validation, responsables |
| R002 | 1 | V | Mesurer le vrai problème utilisateur (déplacements, temps, demandes satisfaites) |
| R003 | 1 | M | Stock physique / disponible / publié ; fraîcheur |
| R004 | 1 | M | Un identifiant n'est ni une preuve ni une autorisation |
| R005 | 1 | C | Choix explicite de la pharmacie destinataire |
| R006 | 1 | Q | Identifiant métier ≠ adresse réseau |
| R007 | 2 | M | L'analogie ne prouve pas l'isolation ; politiques d'accès |
| R008 | 2 | M | ACK réseau ≠ confirmation métier ≠ preuve de délivrance |
| R009 | 2 | M | Diagrammes de séquence avec erreurs et timeouts |
| R010 | 2 | C | Identité du prescripteur, destinataire autorisé, révocation, pas de dossier clinique |
| R011 | 2 | Q | Quantifier le besoin sans inventer de statistiques |
| R012 | 3 | M | « Aucune trace » trop absolu |
| R013 | 3 | M | Délais de fraîcheur, confirmation, notification ; pannes |
| R014 | 3 | C | Aucune substitution automatique |
| R015 | 3 | C | « Stock réel » incohérent avec « indicatif » |
| R016 | 3 | M | Brouillon / émission / transmission ; moment du verrouillage |
| R017 | 4 | C | Contradiction clinique hors périmètre / F-PAT-004 |
| R018 | 4 | Q | Personne, rôle, qualification, organisation, appartenance |
| R019 | 4 | V | Preuve papier ≠ prescription signée |
| R020 | 5 | C | Titre métier ≠ habilitation à prescrire |
| R021 | 5 | M | Recevoir une ordonnance ≠ droit perpétuel |
| R022 | 5 | M | Effets de l'annulation sur délivrances, réservations, reçus |
| R023 | 6 | C | Trois familles d'espaces incompatibles avec §8.1 |
| R024 | 6 | M | Justifier Patient/Malade |
| R025 | 6 | M | OTP ≠ identité civile ; doublons, mineurs, représentants |
| R026 | 6 | M | Pourquoi des antécédents ? |
| R027 | 6 | C | Modéliser le consentement et sa révocation |
| R028 | 6 | C | F-PAT-004 contredit le hors-périmètre |
| R029 | 6 | M | Lectures paginées ; séparer clinique et commercial |
| R030 | 6 | M | États de prescription, transmission, exécution distincts |
| R031 | 7 | C | Identité des lignes, quantité, unité, produit exact ; code non secret |
| R032 | 7 | C | « À une seule » ambigu ; révocation, transfert, reliquat |
| R033 | 7 | M | Lectures par acteur ; test d'énumération |
| R034 | 7 | C | Statut calculé par ligne ; délivré + engagé ≤ prescrit |
| R035 | 7 | C | Annuler le reliquat, jamais les actes accomplis |
| R036 | 7 | C | Une photo ne devient pas une ordonnance signée |
| R037 | 7 | M | Correction par mécanisme compensatoire audité |
| R038 | 7 | M | Référentiel médicament distinct des offres |
| R039 | 7 | M | Projection publique : prix daté, indicateur, garde validée |
| R040 | 7 | M | Vol d'oiseau / trajet, rayon, pagination, normalisation |
| R041 | 7 | M | Couverture d'ordonnance par ligne et unité |
| R042 | 7 | M | Demande personnalisée : produit, zone, durée, déduplication |
| R043 | 8 | V | Stock indicatif ; revérifier à la réservation |
| R044 | 8 | C | Ajouter REFUSEE, délivrance partielle, transitions |
| R045 | 8 | C | Panier / demande / blocage / confirmation ; transaction |
| R046 | 8 | M | Délai accepté avant confirmation |
| R047 | 8 | M | Statut, version, dernière mise à jour ; rattrapage |
| R048 | 8 | C | Une seule transition gagnante |
| R049 | 8 | C | Réorientation = nouvelle demande |
| R050 | 8 | C | L'âge seul n'est pas une règle clinique |
| R051 | 8 | C | Physique et bloqué diminués ensemble à la délivrance |
| R052 | 8 | M | Qui atteste le règlement ; pas de paiement en ligne |
| R053 | 8 | C | Reçu : paiement ou délivrance ? |
| R054 | 8 | C | PENDING/PAID/CANCELLED = états de règlement |
| R055 | 9 | Q | Pourquoi huit devises ? XAF |
| R056 | 9 | C | Cardinalité des reçus |
| R057 | 9 | M | Événements, destinataires, contenu neutre |
| R058 | 9 | M | Pas de fuite entre employés et pharmacies |
| R059 | 9 | M | Alerte de disponibilité : passage de 0, fraîcheur, rappels |
| R060 | 9 | Q | Pagination, filtre non lu, marquage idempotent |
| R061 | 9 | M | Conversation liée à une réservation |
| R062 | 9 | C | Pas de contenu clinique dans l'audit |
| R063 | 9 | V | correlationId, identifiant d'opération, rejeu |
| R064 | 9 | C | Admin sans contenu clinique ; rôle d'audit restreint |
| R065 | 9 | M | Append-only ≠ inaltérable |
| R066 | 10 | M | Référence / offre / lots ; retrait sans perte |
| R067 | 10 | C | Zéro disponible ; mouvements, inventaires |
| R068 | 10 | M | Horaires, exceptions, gardes datées validées |
| R069 | 10 | C | Préparation et refus manquants ; pas de PATCH statut libre |
| R070 | 10 | C | Revérifier à la délivrance |
| R071 | 10 | M | Accès privé vs projection publique ; contexte actif |
| R072 | 10 | M | Utiliser les API du Core, ne pas le dupliquer |
| R073 | 10 | C | Vérification de personne / habilitation / agrément ; expiration |
| R074 | 10 | C | Compte, appartenance, rôle, délégation, session |
| R075 | 10 | C | Référentiel modifié avec source, version, approbation |
| R076 | 10 | M | Agrégations et seuils de confidentialité |
| R077 | 11 | C | Le JWT ne suffit pas |
| R078 | 11 | M | Variantes du scénario 1 |
| R079 | 11 | M | Lisibilité ≠ validité ; état « non vérifiable » |
| R080 | 12 | C | Pas d'équivalence thérapeutique automatique |
| R081 | 12 | C | Hors ligne : commandes, idempotence, conflits |
| R082 | 12 | V | Intention locale vs confirmation serveur |
| R083 | 12 | M | Frontières des modules, contrats avec le Core |
| R084 | 12 | M | Harmoniser avec les trois espaces |
| R085 | 12 | M | Champs structurants hors JSONB |
| R086 | 13 | M | Latence mesurable ; l'état durable fait foi |
| R087 | 13 | C | Exports : quelles données, qui, contrôle |
| R088 | 13 | M | Conditions d'acceptation dès maintenant |
| R089 | 13 | M | OTP ≠ identité civile |
| R090 | 14 | Q | Hachage, pas chiffrement ; déléguer au Core |
| R091 | 14 | M | NAT, abus de verrouillage, récupération |
| R092 | 14 | C | Révocation effective des jetons |
| R093 | 14 | C | Isolation trop absolue vs projections publiques |
| R094 | 14 | M | Codes de session : portée, durée, révocation |
| R095 | 15 | C | Titulaire et personnel : permissions différentes |
| R096 | 15 | M | Chiffrement des fichiers, sauvegardes, clés |
| R097 | 15 | M | Fichiers : quarantaine, stockage privé, métadonnées |
| R098 | 15 | C | L'empreinte ne prouve pas l'origine |
| R099 | 16 | C | Révocation effective, caches, exports remis |
| R100 | 16 | M | Effacement : décision motivée, conservation |
| R101 | 16 | M | Audit dans la transaction |
| R102 | 16 | C | Tester la restauration |
| R103 | 16 | C | Invariant de reliquat absent des tableaux |
| R104 | 17 | C | Documenter le cadre réglementaire ; données synthétiques |
| R105 | 17 | M | Définir précisément la mesure de performance |
| R106 | 17 | M | SLO, budget d'erreurs |
| R107 | 18 | C | Le logiciel ne garantit pas la vérité physique |
| R108 | 18 | M | Signalement d'erreur sans fonctionnalité dédiée |
| R109 | 18 | Q | Livrables de conception |
| R110 | 18 | M | Tests de concurrence, idempotence, droits, restauration |
| R111 | 19 | V | Test de la dernière boîte en vraie concurrence |
| R112 | 19 | C | Test « un reçu » selon la cardinalité |
| R113 | 19 | M | Hors ligne : coupure avant et après validation |
| R114 | 19 | V | La réserve sur le stock doit devenir une règle et un test |
| R115 | 20 | V | Distinction code / authenticité à reporter dans F-ORD |
| R116 | 20 | M | Ne jamais prétendre disponible un produit non délivrable |
| R117 | 20 | C | Signature technique vs probante |
| R118 | 20 | C | Alternatives : initiales ou différées ? |
| R119 | 21 | V | Outil de coordination, pas prescripteur |

## Annexe B. Couverture des remarques

| Thème | Remarques | Traité en |
|---|---|---|
| Document et démarche | R001, R002, R011, R012, R088, R105, R106, R109 | En-tête, §2.1, §9 |
| Analogie réseau, identifiants | R004, R006, R007, R008, R009 | §2.1, §3.3, §6 |
| Dossier clinique | R017, R024, R026, R028, R029 | D1 |
| Identité, habilitation, personnel | R018, R020, R025, R073, R074, R077, R089, R090, R091, R092, R094, R095 | D2, D11, §3.1, §5.5, §7, IDN |
| Partage et consentement | R005, R010, R021, R027, R032, R049, R099 | D4, §5.2, PAR |
| Prescription | R016, R022, R030, R031, R033, R034, R035, R037, R098, R115, R117 | D3, §5.1, ORD |
| Ordonnance papier | R019, R036, R079 | §3.3, PAP |
| Référentiel, offres, stock | R003, R015, R038, R043, R050, R066, R067, R075, R107, R114, R116 | D5, D6, D8, §3.2, REF, STK |
| Horaires et gardes | R068 | PHA-04 |
| Recherche, alternatives, alertes | R014, R039, R040, R041, R042, R059, R071, R080, R093, R118 | D7, §4, REC, NOT-04 |
| Réservation | R044, R045, R046, R047, R048, R051, R069, R070, R103, R111 | §5.3, §5.6, RES |
| Règlement et reçu | R052, R053, R054, R055, R056, R112 | D9, D10, §5.4, REG |
| Notifications, messages, temps réel | R013, R057, R058, R060, R061, R086 | D14, NOT, MSG, §9 |
| Audit | R062, R063, R064, R065, R101 | AUD, I9 |
| Espaces et architecture | R023, R072, R083, R084, R085 | D12, §4 |
| Hors ligne | R078, R081, R082, R113 | D13, §6 |
| Fichiers, données, sauvegardes, statistiques | R076, R087, R096, R097, R100, R102 | D16, PAP-01, TEC-03, TEC-05, ADM-01, CNF |
| Signalement | R108 | D15, SIG-01 |
| Tests | R110 | §9 |
| Cadre réglementaire et positionnement | R104, R119 | D17 |
