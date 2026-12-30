#!/usr/bin/env bash
# TEC-05 : restauration d'une sauvegarde faite par scripts/sauvegarde.sh.
#
#   ./scripts/restaurer.sh sauvegardes/proxymedoc-base-AAAAMMJJTHHMMSSZ.dump \
#                          [sauvegardes/proxymedoc-fichiers-AAAAMMJJTHHMMSSZ.tar.gz] --oui
#
# REMPLACE la base et les fichiers actuels. Sans --oui, le script affiche ce qu'il ferait et s'arrête.
# Mêmes variables que sauvegarde.sh (COMPOSE_FILE, SERVICE_BASE, SERVICE_APP).
set -euo pipefail

COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.prod.yml}"
SERVICE_BASE="${SERVICE_BASE:-postgres}"
SERVICE_APP="${SERVICE_APP:-app}"
compose() { docker compose -f "$COMPOSE_FILE" "$@"; }

BASE=""; FICHIERS=""; CONFIRME=false
for arg in "$@"; do
  case "$arg" in
    --oui) CONFIRME=true ;;
    *.dump) BASE="$arg" ;;
    *.tar.gz) FICHIERS="$arg" ;;
    *) echo "Argument inconnu : $arg" >&2; exit 2 ;;
  esac
done
[ -n "$BASE" ] && [ -f "$BASE" ] || { echo "Indiquez une sauvegarde de base existante (.dump)." >&2; exit 2; }
[ -z "$FICHIERS" ] || [ -f "$FICHIERS" ] || { echo "Archive de fichiers introuvable : $FICHIERS" >&2; exit 2; }

# Contrôle d'intégrité si l'empreinte a été produite avec la sauvegarde.
EMPREINTES="$(dirname "$BASE")/proxymedoc-$(basename "$BASE" .dump | sed 's/^proxymedoc-base-//').sha256"
if [ -f "$EMPREINTES" ]; then
  ( cd "$(dirname "$BASE")" && sha256sum --check --ignore-missing "$(basename "$EMPREINTES")" )
fi

echo "Base     : $BASE ($(compose exec -T "$SERVICE_BASE" pg_restore --list < "$BASE" | grep -c 'TABLE DATA') tables)"
echo "Fichiers : ${FICHIERS:-(non restaurés)}"
if ! $CONFIRME; then
  echo "Rien n'a été modifié. Relancez avec --oui pour remplacer la base et les fichiers actuels."
  exit 0
fi

echo "Arrêt de l'application pendant la restauration…"
compose stop "$SERVICE_APP"

echo "Restauration de la base…"
# --clean --if-exists : les objets existants sont supprimés puis recréés (le journal d'audit refuse
# UPDATE, DELETE et TRUNCATE, mais pas la suppression de la table elle-même).
compose exec -T "$SERVICE_BASE" sh -c \
  'pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --clean --if-exists --no-owner --single-transaction' < "$BASE"

if [ -n "$FICHIERS" ]; then
  echo "Restauration des fichiers envoyés…"
  # L'archive contient le dossier « uploads » : il est recopié dans /app.
  gunzip -c "$FICHIERS" | compose cp - "$SERVICE_APP:/app/"
fi

echo "Redémarrage de l'application…"
compose start "$SERVICE_APP"
echo "Restauration terminée. Vérifiez ensuite GET /actuator/health et GET /api/admin/audit/verification."
