#!/usr/bin/env bash
# TEC-05 : sauvegarde quotidienne de ProxyMédoc (base PostgreSQL + fichiers envoyés).
#
# À lancer sur le serveur, depuis le dossier du déploiement, par exemple chaque nuit :
#   15 2 * * * cd /opt/proxymedoc && ./scripts/sauvegarde.sh >> sauvegardes/sauvegarde.log 2>&1
#
# Variables (facultatives) :
#   COMPOSE_FILE     fichier compose          (défaut : docker-compose.prod.yml)
#   DOSSIER          dossier des sauvegardes  (défaut : ./sauvegardes)
#   RETENTION_JOURS  jours conservés          (défaut : 7)
#   SERVICE_BASE     service PostgreSQL       (défaut : postgres)
#   SERVICE_APP      service applicatif       (défaut : app ; ses fichiers sont dans /app/uploads)
set -euo pipefail

COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.prod.yml}"
DOSSIER="${DOSSIER:-./sauvegardes}"
RETENTION_JOURS="${RETENTION_JOURS:-7}"
SERVICE_BASE="${SERVICE_BASE:-postgres}"
SERVICE_APP="${SERVICE_APP:-app}"
HORODATAGE="$(date -u +%Y%m%dT%H%M%SZ)"
compose() { docker compose -f "$COMPOSE_FILE" "$@"; }

mkdir -p "$DOSSIER"
BASE="$DOSSIER/proxymedoc-base-$HORODATAGE.dump"
FICHIERS="$DOSSIER/proxymedoc-fichiers-$HORODATAGE.tar.gz"

echo "[$HORODATAGE] Sauvegarde de la base…"
# Format personnalisé (-Fc) : compressé, restaurable table par table avec pg_restore.
compose exec -T "$SERVICE_BASE" sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' > "$BASE.partiel"
# Une archive illisible ne doit jamais remplacer une bonne sauvegarde.
compose exec -T "$SERVICE_BASE" pg_restore --list < "$BASE.partiel" > /dev/null
mv "$BASE.partiel" "$BASE"

echo "[$HORODATAGE] Sauvegarde des fichiers envoyés…"
compose cp "$SERVICE_APP:/app/uploads" - | gzip -9 > "$FICHIERS.partiel"
gzip -t "$FICHIERS.partiel"
mv "$FICHIERS.partiel" "$FICHIERS"

( cd "$DOSSIER" && sha256sum "$(basename "$BASE")" "$(basename "$FICHIERS")" > "proxymedoc-$HORODATAGE.sha256" )

echo "[$HORODATAGE] Rotation : suppression des sauvegardes de plus de $RETENTION_JOURS jours…"
find "$DOSSIER" -maxdepth 1 -type f -name 'proxymedoc-*' -mtime +"$RETENTION_JOURS" -print -delete

echo "[$HORODATAGE] Terminé : $(du -h "$BASE" | cut -f1) (base), $(du -h "$FICHIERS" | cut -f1) (fichiers)."
