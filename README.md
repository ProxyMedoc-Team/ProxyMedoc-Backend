# proxymedoc-backend

Projet généré par Yowyob Initializr.

## Stack

- Java 21
- Spring Boot 4.0.6
- Architecture hexagonale
- Web: webflux
- Persistence: r2dbc
- Features: postgresql,liquibase,openapi,actuator,kernel-client,docker,github-actions

## Démarrer en 5 minutes (développement)

Sans clé Kernel, le backend tourne en **mode développement** : comptes locaux et données de
démonstration (pharmacies et médicaments à Yaoundé). C'est le mode à utiliser pour travailler.

### Prérequis

- **JDK 21 ou plus** (`java -version`). Maven n'est pas nécessaire : utiliser `./mvnw` (`mvnw.cmd` sous Windows).
- **PostgreSQL 14 ou plus** installé, **ou** Docker Desktop.
- Node.js 18+ seulement pour le scénario de bout en bout `scripts/e2e-dev.mjs`.

### 1. Récupérer le code

```bash
git clone https://github.com/nzadensangou/ProxyMedoc-Backend.git
cd ProxyMedoc-Backend
git checkout -b feature/ma-tache    # travailler sur sa propre branche
```

### 2. Créer le fichier `.env`

```bash
cp .env.example .env                # Windows PowerShell : Copy-Item .env.example .env
```

Puis, dans `.env`, renseigner au minimum :

| Variable | Valeur pour le développement |
|---|---|
| `DB_PASSWORD` | Mot de passe choisi pour l'utilisateur PostgreSQL `proxymedoc` |
| `DEV_AUTH_ENABLED` | `true` |
| `DEV_AUTH_SECRET` | Au moins 32 caractères aléatoires (voir ci-dessous) |
| `DEMO_DATA_ENABLED` | `true` |
| `ADMIN_EMAILS` | Ton adresse e-mail : ce compte devient ADMIN à sa première connexion |

Générer un secret : `openssl rand -base64 48`, ou sous PowerShell
`[Convert]::ToBase64String((1..48 | % { Get-Random -Max 256 }) -as [byte[]])`.

**Le fichier `.env` n'est jamais commité** (il est dans `.gitignore`). Ne jamais y mettre ni partager
de vraie clé Kernel ou ORS : elles sont fournies à part.

### 3a. Lancer avec un PostgreSQL installé

Créer l'utilisateur et la base une seule fois (avec `psql -U postgres`) :

```sql
CREATE USER proxymedoc WITH PASSWORD 'le-meme-que-DB_PASSWORD';
CREATE DATABASE proxymedoc OWNER proxymedoc;
```

Puis :

```bash
./mvnw test              # tests unitaires et de sécurité ; ceux sur PostgreSQL démarrent
                         # un conteneur si Docker tourne, sinon ils sont ignorés
./mvnw spring-boot:run   # Liquibase crée les tables au premier démarrage
```

### 3b. Ou lancer tout avec Docker

```bash
docker compose up --build
```

Le Compose démarre PostgreSQL (exposé sur le port 5433 de la machine) et l'application ; il remplace
lui-même `DB_HOST` par le service `postgres`.

### 4. Vérifier

- Santé : http://localhost:8080/actuator/health → `{"status":"UP"}`
- Documentation interactive : http://localhost:8080/swagger-ui.html
- Liste des routes et formats : [API_ROUTES.md](API_ROUTES.md)

Créer un compte avec `POST /api/auth/register` (voir API_ROUTES.md), puis se connecter avec
`POST /api/auth/login`. Le compte dont l'e-mail figure dans `ADMIN_EMAILS` est administrateur.

### Règles d'équipe

- Une branche par tâche, partie de `main`, et une pull request pour revenir.
- Chaque push sur une branche ouvre automatiquement une pull request vers `main`. Pour une PR
  empilée (par exemple P2 sur P1), ajouter `[sans-pr]` dans le message du dernier commit, puis
  ouvrir la PR manuellement vers la branche parente.
- Ne jamais commiter `.env`, `application-local.properties` ni le dossier `uploads/`.
- Toute modification de base passe par un **nouveau** fichier Liquibase dans
  `src/main/resources/db/changelog/` (ne jamais modifier un fichier déjà fusionné), ajouté à
  `db.changelog-master.yaml`.

Le bloc 6 (journal d'audit, idempotence, tri des listes, liens de fichiers, supervision) est décrit
dans [docs/AUDIT.md](docs/AUDIT.md) ; la sauvegarde et la restauration dans
[docs/SAUVEGARDE.md](docs/SAUVEGARDE.md).

## Portage de l'ancien backend ProxyMédoc

Ce projet reprend l'ancien backend Spring MVC/JPA/MySQL dans le squelette DevStarter
(WebFlux, R2DBC, architecture hexagonale). Les chemins REST et les formats JSON sont conservés pour
que le frontend existant continue de fonctionner. Les raisons de la migration et de chaque choix
technique sont expliquées dans [docs/MIGRATION_DEVSTARTER.md](docs/MIGRATION_DEVSTARTER.md).

| Couche | Contenu |
|---|---|
| `domain` | Modèle (pharmacie, médicament, stock, réservation, ordonnance, notification) et règles métier |
| `application` | Cas d'usage (`port/in`), ports sortants (`port/out`), services |
| `adapter/in/web` | Contrôleurs REST, sécurité, gestion des erreurs |
| `adapter/out` | Persistance R2DBC, Kernel, stockage local des fichiers, OpenRouteService |

### Authentification

Trois modes, choisis au démarrage :

1. **Kernel Yowyob** (`KERNEL_API_KEY` renseignée) : `/api/auth/login` et `/api/auth/register` sont
   relayés au Kernel ; les jetons RS256 sont vérifiés avec la JWKS du Kernel. Le profil ProxyMédoc
   (rôle, pharmacie) est stocké localement et lié au compte Kernel par son `sub`.
2. **Développement** (`KERNEL_API_KEY` vide, `DEV_AUTH_ENABLED=true`, `DEV_AUTH_SECRET` ≥ 32
   caractères) : comptes locaux (table `compte_dev`), jetons HS256. **Jamais en production.**
3. Sinon, la connexion répond 503 (service d'identité indisponible).

Les adresses listées dans `ADMIN_EMAILS` deviennent ADMIN à leur première connexion. Un compte
connecté sans profil ProxyMédoc reçoit `profilRequis: true` sur `/api/auth/me` et doit terminer
son inscription.

### Pharmacie = organisation Kernel

À l'inscription d'un pharmacien, une organisation est créée dans le Kernel (au mieux : un échec
n'empêche pas l'inscription) et son identifiant est conservé dans `pharmacie.organisation_id`.

### Variables propres à ProxyMédoc

| Variable | Rôle |
|---|---|
| `ADMIN_EMAILS` | Comptes promus ADMIN |
| `CORS_ALLOWED_ORIGINS` | Origines du navigateur autorisées |
| `UPLOAD_DIR` | Dossier des fichiers envoyés (photos, documents, ordonnances) |
| `ORS_API_KEY` | OpenRouteService ; sans clé, distances à vol d'oiseau |
| `DEV_AUTH_ENABLED`, `DEV_AUTH_SECRET` | Mode développement (voir plus haut) |

### Reste à faire

- Obtenir `KERNEL_API_KEY` (application déclarée sur Yowyob, validée par un administrateur).
- Remplacer le stockage local et les notifications locales par les services FILE et NOTIFICATION
  du Kernel.
- Migrer les données de l'ancienne base MySQL si nécessaire.

## Kernel

Services consommés :

```text
organization,auth,roles,file,platform,notification,addresses,administration,actor
```

Renseigner les secrets réels dans l’environnement d’exécution, jamais dans Git.

## Production Yowyob

`docker-compose.yml` est réservé au développement local et peut lancer PostgreSQL. En production,
utiliser exclusivement `docker-compose.prod.yml`. Les choix effectifs sont consignés dans
`.yowyob/infrastructure.yaml` : `shared`, `dedicated`, `external` ou `disabled` indépendamment pour
PostgreSQL, Redis, Kafka, Elasticsearch et MinIO. Seuls les services marqués `dedicated` peuvent
être créés par ce Compose ; la CI refuse toute création non déclarée. Traefik reste partagé.

Le `.env` de production n'est jamais commité. Un DevOps le crée avec le playbook
`yowyob/deployment-platform/ansible/playbooks/provision-env.yml` à partir d'un Ansible Vault situé
hors du dépôt. Seul `.env.example`, sans secret, est versionné.
