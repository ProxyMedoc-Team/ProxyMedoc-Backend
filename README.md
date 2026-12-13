# proxymedoc-backend

Projet généré par Yowyob Initializr.

## Stack

- Java 21
- Spring Boot 4.0.6
- Architecture hexagonale
- Web: webflux
- Persistence: r2dbc
- Features: postgresql,liquibase,openapi,actuator,kernel-client,docker,github-actions

## Démarrer

```bash
cp .env.example .env      # puis renseigner DB_PASSWORD, etc. (.env n'est jamais commité)
mvn test
mvn spring-boot:run
```

Base : PostgreSQL (`proxymedoc` / `proxymedoc` par défaut). Le schéma est créé par Liquibase
(`src/main/resources/db/changelog/001-schema-proxymedoc.sql`).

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
