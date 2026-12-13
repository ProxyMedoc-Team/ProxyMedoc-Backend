# ProxyMédoc : migration du backend vers DevStarter (Yowyob)

Ce document explique **pourquoi** le backend de ProxyMédoc a été reconstruit sur un squelette
DevStarter, **comment** la migration a été faite, et **pourquoi chaque module** a été retenu ou écarté.
Il s'adresse à l'équipe de développement et à l'encadrant.

| | |
|---|---|
| Ancien backend | dépôt `nzadensangou/ProxymedocsV2`, dossier `proxymedoc-backend-main/` : Spring MVC, JPA, MySQL |
| Nouveau backend | ce dépôt, `nzadensangou/ProxyMedoc-Backend` : WebFlux, R2DBC, PostgreSQL |
| Généré le | 11 décembre 2026 par l'équipe, DevStarter (Yowyob Initializr 4.3.0), modèle `backend-spring-hexagonal` 0.1.0 |
| Documents liés | `docs/CONCEPTION_BACKEND.md`, `docs/ProxyMedoc_Fonctionnalites_Backend.pdf`, `API_ROUTES.md` |

---

## 1. En bref

- Le backend est désormais **une application cliente du Kernel Yowyob** (`kernel-consumer`), générée
  avec DevStarter et conforme aux standards Yowyob (architecture, déploiement, CI).
- **Tout ce que le Kernel fait déjà n'est plus recodé** : comptes, connexion, organisations,
  employés, fichiers, notifications. ProxyMédoc garde uniquement son métier : catalogue, stock,
  recherche géographique, réservations, ordonnances.
- Les **routes et les formats JSON de l'ancien backend ont été conservés**, pour que le frontend
  existant continue de fonctionner pendant la transition.
- L'ancien backend **reste disponible** dans le dépôt `ProxymedocsV2` comme référence ; il n'est pas supprimé.

---

## 2. Point de départ : l'ancien backend

L'ancien backend (Spring Boot 3.5, Spring MVC, JPA/Hibernate, MySQL) avait été remis en route et
sécurisé, mais présentait des limites structurelles :

| Limite | Conséquence |
|---|---|
| Authentification maison (JWT HS256 signé par l'application, compte admin créé par mot de passe) | Sécurité à maintenir nous-mêmes ; mot de passe admin à gérer ; aucun lien avec l'identité Yowyob |
| Pas de notion d'organisation | Une pharmacie n'était qu'une ligne de table ; impossible d'y rattacher du personnel proprement |
| Architecture en couches classique (contrôleur → service → repository) | Logique métier mêlée à JPA et aux contrôleurs ; difficile à tester et à répartir entre plusieurs développeurs |
| Schéma de base créé automatiquement par Hibernate (`ddl-auto`) | Pas d'historique des changements de schéma ; risque de perte de données en production |
| Stockage de fichiers, notifications : code maison | Doublon avec des services que Yowyob fournit déjà |
| Aucun standard de déploiement | Pas de Dockerfile ni de CI alignés avec la plateforme Yowyob |

---

## 3. Objectifs de la migration

1. **Réutiliser le Kernel Yowyob** au lieu de recoder l'identité, les organisations, les fichiers et
   les notifications.
2. **Respecter les standards Yowyob** (structure de projet, conventions, déploiement, CI) pour que le
   projet puisse être déployé et maintenu sur la plateforme.
3. **Séparer le métier de la technique** (architecture hexagonale), pour tester les règles sans base
   de données et répartir le travail entre 4 ou 5 développeurs.
4. **Fiabiliser les données** : PostgreSQL et un schéma versionné (Liquibase).
5. **Ne rien casser pendant la transition** : mêmes routes, mêmes réponses JSON que l'ancien backend.

---

## 4. Comment le projet a été généré

Le squelette a été produit par **DevStarter** (`https://devstarter.yowyob.com`), l'Initializr de Yowyob.
Les preuves de cette génération sont dans le dépôt :

| Fichier | Ce qu'il prouve |
|---|---|
| `.yowyob/project.yaml` | Type `kernel-consumer`, modèle `backend-spring-hexagonal`, organisation `nzadensangou`, pile choisie, 9 services Kernel consommés |
| `.yowyob/lock.yaml` | Date de génération, version de l'Initializr (4.3.0), liste exacte des fichiers générés |
| `.yowyob/features.json`, `.yowyob/infrastructure.yaml` | Options cochées et services d'infrastructure demandés |
| `FEATURES.md` | « Généré par le moteur de features Yowyob » : le contrat entre les choix et le code produit |
| `API_USAGE.md` | Mode d'emploi du client Kernel |
| `Dockerfile`, `docker-compose*.yml`, `.github/workflows/` | Livraison standard Yowyob |

Le code métier de l'ancien backend a ensuite été **porté à la main** dans ce squelette (section 7).
Le squelette frontend (modèle Next.js) est dans le dépôt `nzadensangou/ProxyMedoc-frontend` ; il n'est pas encore
branché sur ce backend.

---

## 5. Choix techniques et leur justification

### 5.1 Langage et socle

| Choix | Justification |
|---|---|
| **Java 21** | Version LTS imposée par le modèle DevStarter. (En local, la compilation se fait avec le JDK 25 installé, compatible.) |
| **Spring Boot 4.0.6** | Version fournie par le modèle. L'équipe connaît déjà Spring Boot (ancien backend). |
| **Maven + wrapper (`mvnw`)** | Outil du modèle ; le wrapper garantit la même version de Maven chez tout le monde, sans installation. |

### 5.2 Web : WebFlux (réactif) plutôt que Spring MVC

| | |
|---|---|
| **Choix** | Spring WebFlux, avec Reactor (`Mono`, `Flux`) |
| **Pourquoi** | C'est la variante standard du modèle Yowyob `backend-spring-hexagonal`. Le backend passe une grande partie de son temps à **attendre d'autres services** (Kernel Yowyob, OpenRouteService) : le modèle non bloquant de WebFlux traite ces appels sans immobiliser un thread par requête. |
| **Ce qu'il faut savoir** | La variante Spring MVC + JPA proposée par DevStarter **n'a pas pu être générée** (erreur côté serveur DevStarter au moment de la migration). Les deux options ont été comparées et l'équipe a choisi de **garder WebFlux** (option A) plutôt que d'attendre une correction ou de sortir des standards Yowyob. |
| **Contrepartie** | Le style réactif demande un temps d'apprentissage : ne jamais bloquer (pas de `.block()`), enchaîner les opérations avec `flatMap`. |

### 5.3 Base de données : PostgreSQL plutôt que MySQL

| Raison | Détail |
|---|---|
| Standard Yowyob | L'infrastructure Yowyob fournit PostgreSQL ; ce projet a demandé une base **dédiée** (`postgresql: dedicated` dans `.yowyob/infrastructure.yaml`), isolée des autres applications. |
| Accès réactif | Le pilote R2DBC PostgreSQL est le plus mûr ; il fonctionne avec WebFlux sans bloquer. |
| Fonctions utiles au métier | Contraintes `CHECK` (stock jamais négatif), transactions fiables, index avancés pour la recherche. |

En local : PostgreSQL 18, base `proxymedoc`, utilisateur `proxymedoc` (mot de passe dans `.env`, jamais
dans Git).

### 5.4 Accès aux données : R2DBC plutôt que JPA

| | |
|---|---|
| **Choix** | Spring Data R2DBC |
| **Pourquoi** | JPA est bloquant : l'utiliser dans WebFlux annulerait l'intérêt du réactif. R2DBC est l'équivalent non bloquant. |
| **Contrepartie** | Pas de relations automatiques (`@OneToMany`…) ni de chargement paresseux : les liens entre tables sont gérés explicitement dans les adaptateurs. C'est plus de code, mais plus prévisible. |

### 5.5 Schéma : Liquibase plutôt que la génération automatique

| | |
|---|---|
| **Choix** | Liquibase (`src/main/resources/db/changelog/`) |
| **Pourquoi** | Chaque changement de schéma est un fichier versionné, appliqué une seule fois, dans l'ordre, sur toutes les machines et en production. Plus de `ddl-auto` qui modifie la base sans trace. |
| **Règle d'équipe** | On n'édite jamais un changelog déjà appliqué : on en ajoute un nouveau (`002-...sql`). |

### 5.6 Architecture hexagonale

```
domain/        modèle et règles métier (aucune dépendance à Spring ni à la base)
application/   cas d'usage : ports entrants (port/in), ports sortants (port/out), services
adapter/in/    entrées : contrôleurs REST, sécurité, tâches planifiées
adapter/out/   sorties : persistance R2DBC, Kernel, fichiers, OpenRouteService
```

| Raison | Détail |
|---|---|
| Imposée par le modèle Yowyob | `architecture: hexagonal` dans `project.yaml`. |
| Tests sans infrastructure | Les règles (transitions de réservation, stock, ordonnance) se testent sans base ni serveur. |
| Remplacement facile d'un service | Passer du stockage local de fichiers au service FILE du Kernel ne touche qu'un adaptateur, pas le métier. |
| Travail en équipe | Chaque lot travaille derrière des interfaces (ports) ; les blocs ne se marchent pas dessus. |

### 5.7 Modules activés dans DevStarter

| Module | Activé | Justification |
|---|---|---|
| `postgresql` | Oui | Voir 5.3. |
| `liquibase` | Oui | Voir 5.5. |
| `openapi` (springdoc) | Oui | Documentation interactive à jour automatiquement (`/swagger-ui.html`) : le frontend et Postman s'en servent directement. |
| `actuator` | Oui | `/actuator/health` pour savoir si le service et la base fonctionnent ; métriques pour la supervision. |
| `kernel-client` | Oui | Connexion au Kernel Yowyob (section 6). |
| `docker` | Oui | Image et Compose standard pour le déploiement Yowyob. |
| `github-actions` | Oui | Compilation et tests automatiques à chaque envoi sur GitHub. |
| Redis (cache) | **Non** | Volume de données d'un projet de cette taille : pas de besoin de cache pour l'instant. |
| Kafka (messagerie) | **Non** | Les événements (notifications) restent internes à l'application en v1 ; Kafka ajouterait un service à exploiter sans gain. |
| Elasticsearch (recherche) | **Non** | La recherche (nom, DCI, distance, prix) est couverte par PostgreSQL. À réévaluer si les volumes explosent. |
| MinIO (fichiers) | **Non** | Les fichiers iront au service FILE du Kernel ; en attendant, stockage local contrôlé. |

---

## 6. Ce qu'on prend au Kernel Yowyob, ce qu'on garde

| Besoin | Décision | Justification |
|---|---|---|
| Inscription, connexion, jetons, vérification du contact | **Kernel** (AUTH) | Sécurité maintenue par Yowyob ; un seul compte pour l'utilisateur sur la plateforme. |
| Pharmacie | **Kernel** (ORGANIZATION) : une pharmacie = une organisation | Validation, suspension, réouverture et rattachement du personnel existent déjà côté Kernel. |
| Personnel d'officine, rôles | **Kernel** (ACTOR, ROLES ; clients générés) | Comptes personnels invités, plutôt que des codes partagés. |
| Fichiers (photos, ordonnances papier) | **Kernel** (FILE), à brancher | Stockage sécurisé et liens à durée limitée fournis. Stockage local en attendant. |
| Notifications | **Kernel** (NOTIFICATION), à brancher | Envoi, boîte de réception, modèles fournis. Notifications locales en attendant. |
| Adresses | **Kernel** (ADDRESSES), envisagé | Normaliser les adresses des pharmacies. |
| Administration, plateforme | **Kernel** (ADMINISTRATION, PLATFORM ; clients générés) | Opérations d'administration de la plateforme (validation, supervision), à brancher selon les besoins. |
| Catalogue, stock, recherche, réservations, ordonnances, reçus | **Code ProxyMédoc** | C'est le métier propre de ProxyMédoc ; aucun service Kernel ne le couvre. |
| Stock générique du Kernel | **Non retenu en v1** | Il existe, mais nos règles (bloquer le stock **et** vérifier l'ordonnance **dans la même transaction**) seraient difficiles à garantir à travers un appel distant. À réévaluer. |
| Itinéraire | **OpenRouteService** (service externe, déjà utilisé) | Gratuit, couvre le Cameroun ; sans clé, le backend calcule la distance à vol d'oiseau. |

La disponibilité de ces services a été établie à partir de la documentation de l'API du Kernel. Elle
n'a pas encore été testée en conditions réelles : il faut la clé `KERNEL_API_KEY` (section 9).

---

## 7. Décisions prises pendant le portage

| Décision | Justification |
|---|---|
| **Mêmes routes et mêmes JSON** que l'ancien backend | Le frontend existant fonctionne sans modification pendant la transition. |
| **18 anciennes routes retirées** (commandes, variantes de recherche en double, routes avec identifiant d'utilisateur dans l'URL…) | Aucune n'était utilisée par le frontend ; certaines exposaient les données d'autres utilisateurs. Correspondance dans `API_ROUTES.md`. |
| **Trois modes d'authentification** : Kernel (clé renseignée), développement (comptes locaux, `DEV_AUTH_ENABLED=true`), sinon refus (503) | Permet de développer et tester **sans attendre la clé Kernel**, avec la même API. Le mode développement est interdit en production. |
| **Plus de compte admin par mot de passe** : un admin est une adresse listée dans `ADMIN_EMAILS` | Plus aucun mot de passe admin à stocker ou à partager. |
| **Pharmacie liée à son organisation Kernel** (`pharmacie.organisation_id`) | Prépare la gestion du personnel et la validation par le Kernel. |
| **Catalogue propre à chaque pharmacie** (prix et stock par pharmacie) | Choix métier : chaque officine fixe ses prix et gère son stock. La conception cible (D6) ajoute un **référentiel commun** des médicaments, sur lequel chaque pharmacie publie ses offres : les prix et le stock restent propres à chaque pharmacie. |
| **Géolocalisation limitée au Cameroun** | Périmètre du projet ; évite des résultats hors zone. |
| **Données de démonstration** (`DEMO_DATA_ENABLED`) : 4 pharmacies de Yaoundé, 17 médicaments | Tester immédiatement, sans saisie, avec des données **synthétiques** (aucune donnée réelle de patient). |
| **Secrets uniquement dans `.env`** (jamais dans Git) ; `.env.example` sans valeur | Règle Yowyob et règle de sécurité de base. |

---

## 8. Difficultés rencontrées (Spring Boot 4) et solutions

| Problème | Cause | Solution |
|---|---|---|
| Aucune table créée au démarrage | Sous Spring Boot 4, l'auto-configuration Liquibase est dans un module séparé | Ajout de `spring-boot-starter-liquibase` dans `pom.xml` |
| Échec au démarrage : pas de `WebClient.Builder` | Spring Boot 4 ne fournit plus ce composant automatiquement | Construction directe avec `WebClient.builder()` |
| « Cannot encode parameter of type StatutPharmacie » | Les requêtes R2DBC dérivées échouent sur un champ de type énumération | Requêtes écrites avec `@Query` et le statut passé en texte |

---

## 9. Vérifications réalisées

- **66 tests automatiques** au vert : règles métier, services, et 10 tests des règles de sécurité
  (qui peut appeler quoi).
- **Scénario de bout en bout** (`scripts/e2e-dev.mjs`, 29 étapes) sur un PostgreSQL jetable :
  inscription, validation de pharmacie par l'admin, catalogue, recherche, réservation, ordonnance,
  notifications. 29 étapes réussies, aucun échec.
- **Données de démonstration** : chargées une seule fois (pas de doublon au redémarrage) ; la
  recherche « paracetamol » renvoie 4 offres.
- **Lancement local** : `/actuator/health` répond `UP`, `/api/pharmacies` et `/api/medicaments`
  renvoient les données de démonstration.

---

## 10. Limites et suite

| Point | État |
|---|---|
| Clé `KERNEL_API_KEY` | **À obtenir** (application déclarée sur Yowyob, validée par un administrateur). Sans elle, seul le mode développement fonctionne. |
| Fichiers et notifications via le Kernel | Stockage et notifications **locaux** pour l'instant ; adaptateurs à remplacer. |
| Données de l'ancienne base MySQL | Non migrées. À faire seulement si des données réelles doivent être conservées. |
| Nouvelles fonctionnalités | Décrites dans `docs/CONCEPTION_BACKEND.md` (décisions D1 à D17, issues des 119 remarques du relecteur) et dans le PDF des fonctionnalités. **À valider avec l'encadrant** avant de coder. |
| Frontend | L'ancien frontend reste branché sur les routes actuelles ; le squelette Next.js DevStarter est prêt pour la suite. |

---

## 11. Lancer et vérifier

```powershell
cd ProxyMedoc-Backend
$env:JAVA_HOME = "$env:USERPROFILE\.jdks\openjdk-25.0.2"   # Java 21 minimum
.\mvnw.cmd clean test          # compiler et lancer les tests
.\mvnw.cmd spring-boot:run     # démarrer (port 8080 par défaut, APP_PORT dans .env)
```

Puis ouvrir `http://localhost:8080/swagger-ui.html`. Copier `.env.example` en `.env` et renseigner au
minimum `DB_PASSWORD` (et `DEV_AUTH_ENABLED=true` + `DEV_AUTH_SECRET` tant que la clé Kernel manque).
