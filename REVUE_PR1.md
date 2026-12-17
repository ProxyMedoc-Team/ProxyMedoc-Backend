# Revue détaillée — PR #1 « Portage du backend ProxyMédoc »

> Revue initiale : 14/12/2026. Mise à jour : 16/12/2026. **Contre-revue : 17/12/2026** (voir §2 bis).
> Périmètre initial : branche `portage-backend` → PR #1 vers `main`.
> État actuel : PR #1 et PR #2 fusionnées ; correctifs complémentaires appliqués sur `main` local.

---

## 1. Contexte

- Dépôt : `https://github.com/nzadensangou/ProxyMedoc-Backend`
- **PR #1** `portage-backend → main` : **fusionnée** le 15/12/2026 à 00:19 UTC (merge `a6d3aee`). La branche `portage-backend` est entièrement contenue dans `main` (0 commit d'avance).
- **PR #2** `fix/revue-pr1 → main` : **fusionnée** le 15/12/2026 à 02:02 UTC (merge `6d919e5`). Elle corrige B1, B2, B4, I3, I4, I5 et I6.
- `origin/main` = `6d919e5`. Le `main` local a été synchronisé sur cette révision.
- **Correctifs complémentaires du 16/12/2026** : B3 (blocage du stock), I1 (verrous optimistes), I7 partiel, M7, et suppression de deux transactions autour d'I/O disque (I2 partiel).

### Historique

Au moment de la revue initiale, `main` ne contenait que l'ancien squelette DevStarter : tout le backend porté était sur `origin/portage-backend`, donc visible uniquement via la PR #1. C'est ce qui expliquait la confusion. Depuis, la PR #1 a été fusionnée et le backend est le contenu normal de `main`.

### Ce qui a été relu

Code applicatif, domaine, adaptateurs de persistance, sécurité, stockage de fichiers, schéma Liquibase, tests, Dockerfiles, Compose, workflows CI/CD, documentation (`README`, `FEATURES`, `API_USAGE`, `API_ROUTES`, `MIGRATION_DEVSTARTER`, `CONCEPTION_BACKEND`).

---

## 2. Synthèse

Le portage est **de bonne qualité** : architecture hexagonale respectée, domaine sans annotations Spring, validation des uploads robuste, contrôles d'accès globalement cohérents, tests unitaires, schéma SQL contraint.

**État au 16/12/2026** : les quatre bloquants (B1, B2, B3, B4) sont corrigés. Les points importants restants concernent surtout la montée en charge (pagination, N+1, recherche en mémoire) et le durcissement de certaines opérations d'I/O. Le backend est désormais déployable ; les points ouverts ci-dessous sont à traiter avant une charge réelle.

## 2 bis. Contre-revue du 17/12/2026

Les correctifs du 16/12 n'avaient jamais été compilés ni exécutés contre une vraie base. Quatre défauts
y ont été trouvés, dont deux qui rendaient l'application inutilisable. Tous sont corrigés, et un test
d'intégration PostgreSQL (Testcontainers) les couvre désormais.

| ID | Sévérité | Constat | Correctif |
|----|----------|---------|-----------|
| C0 | 🔴 | `ProfilService` ne compilait pas : `verifier(demande, email)` public avait la même signature qu'une méthode privée | Méthode privée renommée `verifierNormalise` |
| C1 | 🔴 | `@Version private Long version = 0L;` : Spring Data jugeait toute nouvelle entité « existante » et faisait un UPDATE au lieu d'un INSERT. Aucune création possible de stock, réservation, ordonnance ou pharmacie ; démarrage en mode démo en échec | `private Long version;` (null ⇒ nouvelle entité) dans les 4 entités |
| C2 | 🔴 | `bloquer`/`liberer` (SQL direct) n'incrémentaient pas `version` : une mise à jour du stock par le pharmacien, lue avant une réservation, écrasait silencieusement `quantite_bloquee` | `version = version + 1` dans les UPDATE |
| C3 | 🟡 | `CatalogueService.retirer` interrogeait les réservations même quand le retrait était refusé (test en échec) | `Mono.defer` |
| I-a | 🟠 | Aucun statut de retrait : une réservation VALIDE restait bloquée jusqu'à expiration et le pharmacien ne pouvait pas descendre la quantité sous le bloqué | Nouveau statut `RETIREE` (VALIDE → RETIREE, pharmacie) ; `StockRepositoryPort.consommer` décrémente stock et bloqué atomiquement |
| I-b | 🟠 | `expirerEchues` en une seule transaction : un conflit annulait toutes les expirations de la nuit | Une transaction par réservation (`TransactionalOperator`), erreur journalisée puis reprise au passage suivant |

Tests : 83 (dont 4 sur PostgreSQL 18 : insertion des agrégats versionnés, deux blocages simultanés de la
dernière boîte, blocage non écrasé par une mise à jour concurrente, retrait/libération). Vérifié que
réintroduire C1 ou C2 fait échouer ces tests.

### Tableau des constats

| ID | Sévérité | Constat | Statut |
|----|----------|---------|--------|
| B1 | 🔴 Bloquant | Élévation de privilèges via l'email d'inscription | ✅ Corrigé (PR #2) |
| B2 | 🔴 Bloquant | PostgreSQL 18 : volume monté au mauvais chemin | ✅ Corrigé (PR #2) |
| B3 | 🔴 Bloquant | Les réservations ne bloquent pas le stock | ✅ Corrigé (16/12) |
| B4 | 🔴 Bloquant | Aucun volume pour `uploads/` en prod | ✅ Corrigé (PR #2) |
| I1 | 🟠 Important | Aucun verrou optimiste : courses sur statuts et stock | ✅ Corrigé (16/12) |
| I2 | 🟠 Important | I/O externes et fichiers dans les transactions | 🟡 Partiel |
| I3 | 🟠 Important | Email non vérifié, squat, 500 sur contraintes uniques | ✅ Corrigé (PR #2) |
| I4 | 🟠 Important | `DB_HOST` de prod incohérent avec le service `postgres` | ✅ Corrigé (PR #2) |
| I5 | 🟠 Important | Healthcheck Postgres interpolé par Compose | ✅ Corrigé (PR #2) |
| I6 | 🟠 Important | Pas de `.dockerignore` | ✅ Corrigé (PR #2) |
| I7 | 🟠 Important | Surface publique large (Swagger, metrics, géo, recherche) | 🟡 Partiel |
| I8 | 🟠 Important | Pas de pagination, N+1, recherche en mémoire | ⏳ Ouvert |
| M1 | 🟡 Mineur | Message d'erreur pouvant valoir `"null"` | ✅ Corrigé (PR #2) |
| M2 | 🟡 Mineur | `email` obligatoire dans le corps même avec un jeton | ✅ Corrigé (16/12) |
| M3 | 🟡 Mineur | Suppression de photos sans suppression des fichiers | ⏳ Ouvert |
| M4 | 🟡 Mineur | Suppression de stock sans nettoyage du médicament/fichiers | ⏳ Ouvert |
| M5 | 🟡 Mineur | `.block()` dans `DonneesDemo` | ⏳ Ouvert (acceptable au démarrage) |
| M6 | 🟡 Mineur | Requête DB à chaque requête HTTP pour le profil | ⏳ Ouvert |
| M7 | 🟡 Mineur | Règle stock sans méthode HTTP explicite | ✅ Corrigé (16/12) |
| M8 | 🟡 Mineur | Image publiée avec `-DskipTests` | ⏳ Ouvert |
| M9 | 🟡 Mineur | Déploiement limité au propriétaire `yowyob` | ⏳ Comportement voulu |
| M10 | 🟡 Mineur | Pas de tests d'intégration PostgreSQL/Liquibase ni e2e en CI | 🟡 Partiel (Testcontainers 17/12, e2e à faire) |
| M11 | 🟡 Mineur | FK sans `ON DELETE` : suppressions bloquées | ⏳ À décider |
| M12 | 🟡 Mineur | Fichiers et notifications locaux | 🟡 Partiel (volume en prod, MinIO à venir) |

### Correctifs appliqués le 16/12/2026

| Domaine | Fichiers |
|---|---|
| Blocage du stock (B3) | `Stock.java`, `StockRepositoryPort.java`, `StockRepositoryAdapter.java`, `StockR2dbcRepository.java`, `ReservationService.java`, `CatalogueService.java`, `002-stock-bloque-et-verrous.sql` |
| Verrous optimistes (I1) | `StockEntity`, `ReservationEntity`, `OrdonnanceEntity`, `PharmacieEntity` (`@Version`), `ApiExceptionHandler` (409) |
| Transactions et I/O (I2 partiel) | `OrdonnanceService.envoyer`, `PharmacieService.majPhotos` |
| Surface publique (I7 partiel) | `application.yml` (metrics retiré, springdoc piloté par `SPRINGDOC_ENABLED`), `docker-compose.prod.yml`, `.env.example` |
| Règle stock (M7) | `SecurityConfiguration` (`PUT`/`DELETE` explicites) |
| Inscription (M2) | `ProfilsUseCase.verifier(demande, email)`, `ProfilService`, `AuthController` |
| Tests | `ReservationServiceTest`, `CatalogueServiceTest`, `StockTest` |
| Divers | `mvnw` rendu exécutable |

---

## 3. Constats bloquants

### B1 — Élévation de privilèges via l'email d'inscription

**Fichier :** `src/main/java/com/yowyob/proxymedoc/application/service/ProfilService.java` → `inscrire(...)`

```java
String email = (d.email() == null || d.email().isBlank() ? identite.email() : d.email())
        .trim().toLowerCase(Locale.ROOT);
...
if (role.equals("patient")) {
    u.setRole(estAdminConfigure(email) ? Role.ADMIN : Role.PATIENT);
```

Le rôle ADMIN est décidé à partir de **l'email fourni dans le corps de la requête**, et non de l'email **vérifié dans le jeton**. Un utilisateur authentifié avec son propre compte peut envoyer :

```json
POST /api/auth/register
{
  "email": "admin@proxymedoc.cm",
  "role": "patient",
  "nom": "X"
}
```

Si `admin@proxymedoc.cm` figure dans `ADMIN_EMAILS` et n'a pas encore de profil :

1. le profil est créé avec `kernel_subject = <sujet du compte attaquant>` ;
2. `role = ADMIN` ;
3. toutes les requêtes suivantes chargent le profil par `kernel_subject` et obtiennent `ROLE_ADMIN` ;
4. l'attaquant accède à `/api/admin/**`, peut valider/suspendre des pharmacies, etc.

Conséquences secondaires :

- **Verrouillage de l'admin réel** : l'email est `UNIQUE`. Si l'attaquant l'a pris, le vrai admin ne peut plus s'inscrire, et `resoudre()` → `creerAdmin()` échoue sur la contrainte d'unicité.
- **Condition d'exploitation** : connaître une adresse de `ADMIN_EMAILS` non encore inscrite. Les adresses d'admin sont souvent publiques ou devinables. Si `ADMIN_EMAILS` est vide (valeur par défaut), la faille est inerte ; dès qu'il est renseigné, elle est exploitable.

**Correctif recommandé :**

1. Utiliser systématiquement `identite.email()` pour l'email stocké et pour `estAdminConfigure`.
2. Rejeter en 400 si `d.email` est présent et différent de `identite.email()` (comparaison insensible à la casse).
3. Supprimer la promotion ADMIN de `inscrire` : `resoudre()` le fait déjà sur la base du jeton vérifié. Un administrateur n'a pas besoin de passer par l'endpoint d'inscription.
4. Ajouter un test : « inscription avec un email différent du jeton et présent dans `ADMIN_EMAILS` → doit rester PATIENT ou être refusée ».

**Priorité :** à corriger avant le merge, le patch est court.

---

### B2 — PostgreSQL 18 : volume au mauvais chemin

**Fichier :** `docker-compose.prod.yml`

```yaml
postgres:
  image: postgres:18-alpine
  volumes: [postgres-data:/var/lib/postgresql/data]
```

En PostgreSQL 18, l'image Docker a changé : `PGDATA` vaut `/var/lib/postgresql/18/docker`, et le point de montage recommandé est **`/var/lib/postgresql`** (le parent). L'entrypoint upstream détecte un montage à `/var/lib/postgresql/data` et refuse de démarrer :

> `Error: in 18+, these Docker images are configured to store database data in a format which is compatible with "pg_ctlcluster"... there appears to be PostgreSQL data in: /var/lib/postgresql/data (unused mount/volume)`

Sur un déploiement neuf, le conteneur Postgres s'arrête en boucle, l'application ne démarre jamais et Liquibase échoue.

**Correctif :**

```yaml
volumes: [postgres-data:/var/lib/postgresql]
```

Alternative : garder l'ancien chemin et ajouter `PGDATA: /var/lib/postgresql/data`. Le montage parent reste la recommandation upstream (futurs `pg_upgrade`).

⚠️ Si un volume existant contient déjà des données à l'ancien chemin, prévoir une migration avant de changer le montage.

---

### B3 — Les réservations ne réservent pas le stock — ✅ corrigé le 16/12/2026

**Constat initial (14/12) :** le code vérifiait `disponible >= quantite` à la création, puis **ne décrémentait ni ne bloquait jamais le stock**, et ne comptait pas les réservations actives. Deux patients pouvaient donc réserver la dernière boîte. La conception cible (`docs/CONCEPTION_BACKEND.md`, §5.3) exige au contraire un **blocage immédiat** (`bloque += q`) dans la transaction.

**Correctif appliqué :**

1. Nouvelle colonne `stock.quantite_bloquee` et contrainte `quantite_bloquee <= quantite_disponible` (`002-stock-bloque-et-verrous.sql`).
2. `Stock.disponible()` = stock physique − unités bloquées ; `Stock.estDisponible()` et la recherche s'appuient dessus.
3. `ReservationService.creer` appelle `stocks.bloquer(...)` **avant** l'insertion : mise à jour conditionnelle atomique en SQL, dans la même transaction. Si 0 ligne est affectée (stock épuisé ou réservé entre-temps), la réservation échoue.
4. Le blocage est libéré sur `REFUSEE`, `ANNULEE` et `EXPIREE` (tâche planifiée), en se basant sur l'ancien statut pour ne jamais libérer deux fois.
5. `CatalogueService` refuse de descendre la quantité sous le stock bloqué et de supprimer un stock encore réservé.
6. `findEnStock` ne renvoie plus que les offres dont le **disponible** est strictement positif.
7. Tests unitaires ajoutés : blocage à la création, échec si le stock change entre-temps, libération à l'annulation et à l'expiration, calcul du disponible.

**Limite levée le 17/12 :** le statut `RETIREE` sort les unités du stock au retrait, et un test d'intégration PostgreSQL valide deux blocages simultanés.

---

### B4 — Les fichiers uploadés ne survivent pas à un redéploiement

**Fichier :** `docker-compose.prod.yml` → service `app`

Le service `app` n'a **aucun volume** pour `uploads/`. Les photos de pharmacies, les documents légaux et surtout **les ordonnances** (données médicales) sont écrits dans le système de fichiers du conteneur. À chaque nouveau conteneur (nouvelle image déployée), tout est perdu.

**Correctif :**

```yaml
app:
  volumes:
    - proxymedoc-uploads:/app/uploads
  environment:
    UPLOAD_DIR: /app/uploads
...
volumes:
  proxymedoc-uploads:
```

À terme : MinIO/S3 (prévu dans la conception), mais le volume est le minimum immédiat.

---

## 4. Constats importants

### I1 — Aucun verrou optimiste — ✅ corrigé le 16/12/2026

`stock`, `reservation`, `ordonnance` et `pharmacie` ont désormais une colonne `version` et `@Version` dans leurs entités. Une mise à jour concurrente lève `OptimisticLockingFailureException`, traduite en **409** par `ApiExceptionHandler`. Le stock critique est en plus protégé par l'UPDATE conditionnel atomique de B3.

**Reste à valider :** un test d'intégration concurrent (deux transitions simultanées sur PostgreSQL) avec Testcontainers.

### I2 — Transactions contenant des I/O externes — 🟡 partiellement corrigé

- ✅ `OrdonnanceService.envoyer` et `PharmacieService.majPhotos` ne sont plus `@Transactional` : une seule sauvegarde suit l'écriture du fichier, sans garder de connexion R2DBC pendant l'I/O disque.
- ⏳ `ProfilService.inscrire` reste `@Transactional` : il écrit des fichiers puis appelle le Kernel (`organisations.creer(...)`, HTTP) à l'intérieur de la transaction.
- ⏳ `CatalogueService.creer` stocke les fichiers avant la sauvegarde en base, dans la transaction.

Conséquences restantes : transactions longues et connexions R2DBC monopolisées (pool par défaut = 10) sur ces deux parcours ; fichiers orphelins si rollback.

**Recommandation :** stocker les fichiers hors transaction (ou après commit), appeler le Kernel après commit / en asynchrone.

### I3 — Email non vérifié, squat d'adresse, 500 sur contraintes uniques — ✅ corrigé (PR #2)

> La PR #2 a aligné l'email sur celui du jeton, refusé les emails divergents et mappé `DataIntegrityViolationException` en 409. Le texte ci-dessous décrit le constat initial.

En plus de B1, l'email du corps peut différer de celui du jeton même pour un patient normal → squat d'adresse possible. En cas de course sur `email` ou `kernel_subject`, `DataIntegrityViolationException` n'est pas mappée → **500 générique** au lieu de 409.

**Recommandation :** même correctif qu'en B1 + handler `DataIntegrityViolationException` → 409.

### I4 — Configuration DB de production incohérente — ✅ corrigé (PR #2)

> `DB_HOST: postgres` et le `depends_on` avec healthcheck sont désormais explicites dans `docker-compose.prod.yml`.

`docker-compose.prod.yml` déclare un service `postgres`, mais `.env.example` dit que le Vault de production remplace `DB_HOST` par `database`, et la valeur par défaut est `localhost`. Si le `.env` du serveur ne met pas `DB_HOST=postgres`, l'application ne joint pas la base et Liquibase échoue au démarrage.

Le manifeste `.yowyob/infrastructure.yaml` indique `postgresql: dedicated` : `DB_HOST=postgres` devrait être explicite.

Ajouter aussi `depends_on` avec `condition: service_healthy` sur Postgres.

### I5 — Healthcheck Postgres : variables interpolées par Compose — ✅ corrigé (PR #2)

> Le healthcheck utilise désormais `$$POSTGRES_USER` et `$$POSTGRES_DB`.

```yaml
test: ["CMD-SHELL", "pg_isready -U $POSTGRES_USER -d $POSTGRES_DB"]
```

`docker compose config` rend `pg_isready -U  -d ` : Compose interpole `$POSTGRES_USER` au parsing, pas dans le conteneur. Cela fonctionne par chance (utilisateur/base par défaut `postgres`), mais c'est faux.

**Correctif :** `$$POSTGRES_USER` et `$$POSTGRES_DB`.

### I6 — Pas de `.dockerignore` — ✅ corrigé (PR #2)

> Un `.dockerignore` a été ajouté (`.git`, `target`, `.env`, `uploads`, IDE).

Le `Dockerfile` fait `COPY . .` sans `.dockerignore`. Le contexte embarque `.git`, `target/`, `uploads/` et surtout **`.env`** s'il existe localement. Le secret peut se retrouver dans le cache de build, et le build est inutilement lourd.

**Ajouter :**

```
.git
target
.env
uploads
.idea
.vscode
```

### I7 — Surface publique un peu large — 🟡 partiellement corrigé le 16/12/2026

- ✅ Swagger/OpenAPI est piloté par `SPRINGDOC_ENABLED` et forcé à `false` dans `docker-compose.prod.yml`.
- ✅ `/actuator/metrics` a été retiré de `management.endpoints.web.exposure.include` (seuls `health` et `info` restent).
- ⏳ `GET /api/geo/**` reste public → consommation du quota OpenRouteService ; rate-limit non implémenté.
- ⏳ `GET /api/pharmacies/search` reste public et **écrit une ligne `recherche` à chaque appel** → spam / write amplification ; rate-limit et limitation de la journalisation anonyme à faire.

**Recommandations restantes :** rate-limit sur `geo` et `search`, et journalisation des recherches anonymes à limiter ou anonymiser.

### I8 — Pagination absente, N+1, recherche en mémoire

- Listes non paginées (`/api/pharmacies`, `/api/medicaments`, réservations, notifications, admin).
- `GET /api/pharmacies/with-stocks` fait un `detailler()` par pharmacie → 2 requêtes par pharmacie (N+1).
- `RechercheOffresService` charge **tout le stock en mémoire** puis filtre (`ClassementOffres`).

**Recommandations :** pagination, requête batch pour `with-stocks`, index trigram/GIN sur la dénomination.

---

## 5. Constats mineurs

- **M1** — ✅ Corrigé (PR #2) : `ApiExceptionHandler.argument(...)` renvoie désormais `"Requête invalide."` si le message est nul.
- **M2** — ✅ Corrigé (16/12) : la pré-vérification utilise l'email du jeton vérifié quand une session existe (`ProfilsUseCase.verifier(demande, email)`) ; le champ n'est requis que pour créer un compte Kernel.
- **M3** — `PharmacieService.majPhotos` supprime les URLs mais pas les fichiers sur disque → fichiers orphelins.
- **M4** — `CatalogueService.retirer` refuse désormais de supprimer un stock encore bloqué (16/12), mais ne nettoie toujours pas le médicament ni ses fichiers.
- **M5** — `DonneesDemo` utilise `.block()` dans un `ApplicationRunner` : acceptable au démarrage, à ne pas reproduire ailleurs.
- **M6** — `ConvertisseurJetons` interroge la base à chaque requête pour charger le profil. Changements de rôle immédiats (bien), mais un cache court (Caffeine, 30 s) serait plus économe.
- **M7** — ✅ Corrigé (16/12) : la règle est désormais explicite pour `PUT` et `DELETE` sur `/api/medicaments/*/stock` ; un futur `GET` ne sera plus couvert par erreur.
- **M8** — `docker-publish.yml` construit l'image avec `-DskipTests` ; rien ne bloque la publication d'une image si les tests de `main` échouent après coup. Envisager `needs: test` ou un workflow unique.
- **M9** — `deploy.yml` ne s'exécute que si `github.repository_owner == 'yowyob'`. Sur le fork `nzadensangou`, un merge sur `main` publie une image GHCR mais **ne déploie rien**.
- **M10** — Pas de tests d'intégration PostgreSQL/Liquibase, pas de test de concurrence, pas de e2e dans le CI (`scripts/e2e-dev.mjs` n'est pas exécuté). Les 66 tests sont majoritairement unitaires et de règles de sécurité.
- **M11** — Les FK n'ont pas de `ON DELETE` : supprimer un utilisateur/pharmacie sera bloqué par les contraintes. À décider pour la v1.
- **M12** — Fichiers et notifications locaux (limite documentée). Le volume manquant (B4) est le problème concret.

---

## 6. Points forts

- **Architecture hexagonale** claire : domaine sans Spring, ports/adaptateurs, services applicatifs lisibles.
- **Validation des uploads** très correcte : extension autorisée + magic numbers + confinement du chemin (`startsWith(racine)`) + noms UUID.
- **Sécurité des fichiers médicaux** : `/uploads/ordonnances/**` est `denyAll`, accès via `GET /api/ordonnances/{id}/fichier` avec contrôle patient/pharmacie. L'admin est volontairement exclu des ordonnances (bon choix de confidentialité).
- **Auth** : trois modes explicites, secret dev ≥ 32 caractères, validation de l'émetteur JWT, rôle chargé depuis la base (révocation immédiate).
- **Schéma Liquibase** : contraintes `UNIQUE` sur `kernel_subject`/`email`, `UNIQUE (medicament_id, pharmacie_id)` sur le stock, FK et index pertinents. Aucune requête SQL concaténée.
- **Tests** : matrice de règles d'accès, propriété du catalogue, transitions de réservation, classement des offres, stockage local.
- **Compatibilité frontend** : formats JSON et routes historiques conservés.
- **CI** : `check-production-compose.sh` vérifie le contrat d'infra partagée (réseau `yowyob`, image `APP_IMAGE`, healthcheck).

---

## 7. Plan recommandé

### Fait

1. ✅ **B1** (élévation de privilèges), **B2** (PostgreSQL 18), **B4** (volume uploads), **I3**, **I4**, **I5**, **I6** — PR #2.
2. ✅ **B3** (blocage du stock), **I1** (verrous optimistes), **I7 partiel** (Swagger/metrics), **M2** (email du jeton), **M7** — 16/12/2026.
3. ✅ **I2 partiel** : `OrdonnanceService.envoyer` et `PharmacieService.majPhotos` sortis des transactions.

### Reste avant une charge réelle

4. **I2** : sortir `ProfilService.inscrire` et `CatalogueService.creer` des transactions pendant les I/O (ou déplacer les fichiers / l'appel Kernel après commit).
5. **I8** : pagination des listes, requête batch pour `with-stocks`, index trigram/GIN sur la dénomination.
6. **I7** : rate-limit sur `geo` et `search`, limitation de la journalisation anonyme.
7. **M3 / M4 / M6** : finitions (nettoyage des fichiers, cache du profil).
8. **M10** : ✅ Testcontainers PostgreSQL en place (17/12), avec un test de concurrence sur le stock. Reste : e2e dans le CI.
9. **M8** : exécuter les tests avant de publier l'image (`docker-publish.yml`).

### Position sur le merge

La PR #1 et la PR #2 sont fusionnées. Les quatre bloquants sont corrigés. Le backend est déployable ; les points ci-dessus sont des prérequis de montée en charge, pas des blocages de mise en ligne.

---

## 8. Annexe — commandes de vérification

```bash
# État des branches
git log --oneline --graph --decorate -10

# Vérifier que portage-backend est bien contenue dans main
git merge-base --is-ancestor origin/portage-backend origin/main && echo "portage-backend est dans main"

# Lancer les tests
./mvnw -q test

# Compter les tests
git grep -c '@Test' -- 'src/test/**/*.java'

# Rendre le Compose de production pour inspecter les volumes
DB_NAME=proxymedoc DB_USERNAME=proxymedoc DB_PASSWORD=secret \
  APP_IMAGE=x:y docker compose -f docker-compose.prod.yml config
```
