# Sauvegarde et restauration (TEC-05)

Deux scripts, à lancer sur le serveur depuis le dossier du déploiement (celui qui contient
`docker-compose.prod.yml`) :

- `scripts/sauvegarde.sh` : base PostgreSQL et fichiers envoyés ;
- `scripts/restaurer.sh` : remet une sauvegarde en place.

## Sauvegarde quotidienne

```bash
# crontab -e (utilisateur qui peut lancer docker) : chaque nuit à 2 h 15 UTC
15 2 * * * cd /opt/proxymedoc && ./scripts/sauvegarde.sh >> sauvegardes/sauvegarde.log 2>&1
```

Chaque exécution produit, dans `./sauvegardes` :

| Fichier | Contenu |
|---|---|
| `proxymedoc-base-AAAAMMJJTHHMMSSZ.dump` | `pg_dump -Fc` de la base (compressé, restaurable avec `pg_restore`) |
| `proxymedoc-fichiers-AAAAMMJJTHHMMSSZ.tar.gz` | Le dossier `/app/uploads` (photos, ordonnances, documents) |
| `proxymedoc-AAAAMMJJTHHMMSSZ.sha256` | Empreintes des deux fichiers, contrôlées avant toute restauration |

- **Contrôle** : une sauvegarde illisible (dump refusé par `pg_restore --list`, archive corrompue)
  ne remplace jamais la précédente.
- **Rotation** : les fichiers de plus de 7 jours sont supprimés (`RETENTION_JOURS`).
- **Copie hors serveur** : à prévoir avec l'hébergement (`rclone`, stockage objet…). Une sauvegarde
  restée sur la même machine ne protège pas d'une perte du serveur.

Variables facultatives : `COMPOSE_FILE` (défaut `docker-compose.prod.yml`), `DOSSIER`,
`RETENTION_JOURS`, `SERVICE_BASE` (défaut `postgres`), `SERVICE_APP` (défaut `app`).

## Restauration

```bash
# 1. Aperçu : vérifie les empreintes et affiche ce qui serait restauré, sans rien modifier
./scripts/restaurer.sh sauvegardes/proxymedoc-base-20261230T001921Z.dump \
                       sauvegardes/proxymedoc-fichiers-20261230T001921Z.tar.gz

# 2. Restauration réelle (remplace la base et les fichiers actuels)
./scripts/restaurer.sh sauvegardes/proxymedoc-base-20261230T001921Z.dump \
                       sauvegardes/proxymedoc-fichiers-20261230T001921Z.tar.gz --oui
```

Le script arrête l'application, restaure la base en une seule transaction (`pg_restore --clean
--if-exists --single-transaction`), recopie les fichiers, puis redémarre l'application.

Ensuite :

1. `GET /actuator/health` doit répondre `UP` ;
2. `GET /api/admin/audit/verification` doit répondre `"valide": true` ;
3. ouvrez une ordonnance papier et une photo de pharmacie pour vérifier les fichiers.

**Bon à savoir** : le journal d'audit refuse `UPDATE`, `DELETE` et `TRUNCATE`, mais pas la
suppression de la table entière. C'est ce que fait `pg_restore --clean` avant de la recréer à
l'identique. Après restauration, il refuse de nouveau toute modification.

## Essai de restauration documenté

**Date** : 30 décembre 2026, sur une machine de développement (Docker Compose 5.8.1,
PostgreSQL 18).

Déroulé :

1. Deux piles Compose jetables (`source` et `cible`), chacune avec un service `postgres` et un
   service `app` portant le volume `/app/uploads`.
2. Backend lancé sur la base `source` avec les données de démonstration
   (`DEMO_DATA_ENABLED=true`) :
   - 17 médicaments, 17 stocks et 17 mouvements ;
   - 17 lignes de journal d'audit (acteur système) ;
   - 21 migrations Liquibase.
3. Deux fichiers déposés dans `/app/uploads` de `source`.
4. `scripts/sauvegarde.sh` sur `source` : dump de 120 Ko, archive de 4 Ko, empreintes produites.
5. `scripts/restaurer.sh` sans `--oui` sur `cible` : empreintes « Réussi », 29 tables annoncées,
   rien modifié.
6. `scripts/restaurer.sh --oui` sur `cible`.

Résultats :

| Contrôle | Résultat |
|---|---|
| Journal d'audit : nombre de lignes et MD5 des empreintes dans l'ordre | Identiques |
| Tête de chaîne (`journal_audit_chaine`) | Identique |
| `stock`, `medicament`, `stock_mouvement` : MD5 de toutes les lignes | Identiques |
| Historique Liquibase | 21 migrations des deux côtés |
| Fichiers envoyés | Les 2 fichiers présents, contenu identique |
| `DELETE FROM journal_audit` sur la base restaurée | Refusé (journal toujours protégé) |
| Backend démarré sur la base restaurée | Démarrage normal, `/actuator/health` = `UP` |

**À refaire sur l'environnement de recette avant la mise en production**, avec une vraie
sauvegarde de production, en notant ici la date et le résultat.
