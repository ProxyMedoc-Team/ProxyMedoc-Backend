# Features — proxymedoc-backend

| Feature | Catégorie | Variables | Fichiers impactés |
| --- | --- | --- | --- |
| postgresql | database | DB_HOST, DB_PORT, DB_NAME, DB_USERNAME, DB_PASSWORD | docker-compose.yml, docker-compose.prod.yml, src/main/resources/application.yml |
| liquibase | migration | LIQUIBASE_ENABLED | src/main/resources/db/changelog/db.changelog-master.yaml |
| openapi | api-docs | SWAGGER_SERVER_URL | src/main/resources/application.yml |
| actuator | observability | - | src/main/resources/application.yml |
| docker | delivery | - | Dockerfile, docker-compose.yml, docker-compose.prod.yml |
| github-actions | delivery | - | .github/workflows/ci.yml |
| kernel-client | kernel | KERNEL_BASE_URL, KERNEL_CLIENT_ID, KERNEL_API_KEY, KERNEL_TENANT_ID | API_USAGE.md |

Ce fichier est généré par le moteur de features Yowyob. Il sert de contrat entre les choix Initializr et le code produit.
