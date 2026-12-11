#!/usr/bin/env bash
# Back up Genesis Drop's sign-in data (users, devices, passkeys) before upgrading,
# or the whole database with --all. Read-only: never changes the source database.
#
# MySQL (any container: the old stack's mysql or genesis-mysql):
#   deploy/export-auth-tables.sh mysql <container> [database=genesis_drop] [--all]
#   Uses $MYSQL_ROOT_PASSWORD inside the container if set, otherwise asks for the
#   root password (it is passed to the container in the environment, not on the
#   command line).
#
# H2 file (development setups; stop the app first or it may be mid-write):
#   deploy/export-auth-tables.sh h2 <path/to/genesis-drop.mv.db> <path/to/h2.jar> [--all]
#   Use the H2 jar version the old app shipped with. The file is copied first and
#   only the copy is opened.
#
# Output: ./backup/genesis-drop-<auth|full>-<UTC timestamp>.sql (mode 600).
set -euo pipefail

TABLES=(user_tb device_tb passkey_credential_tb)
stamp=$(date -u +%Y%m%dT%H%M%SZ)
mkdir -p backup
umask 077

usage() { sed -n '2,18p' "$0"; exit 2; }

kind=${1:-}; shift || true
case "$kind" in
  mysql)
    container=${1:?container name}; db=${2:-genesis_drop}; scope=${3:-}
    [[ "$db" == --all ]] && { scope=--all; db=genesis_drop; }
    tables=("${TABLES[@]}"); label=auth
    [[ "$scope" == --all ]] && { tables=(); label=full; }
    out="backup/genesis-drop-${label}-${stamp}.sql"
    dump_args=(--single-transaction --skip-add-drop-table --no-tablespaces --set-gtid-purged=OFF
               --hex-blob --default-character-set=utf8mb4 "$db" "${tables[@]}")
    if docker exec "$container" sh -c 'test -n "$MYSQL_ROOT_PASSWORD"'; then
      docker exec "$container" sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysqldump -uroot "$@"' -- "${dump_args[@]}" > "$out"
    else
      read -r -s -p "MySQL root password for $container: " pw; echo
      docker exec -e MYSQL_PWD="$pw" "$container" mysqldump -uroot "${dump_args[@]}" > "$out"
      unset pw
    fi
    ;;
  h2)
    file=${1:?path to .mv.db}; jar=${2:?path to h2 jar}; scope=${3:-}
    [[ -f "$file" ]] || { echo "no such file: $file" >&2; exit 1; }
    tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
    cp "$file" "$tmp/copy.mv.db"
    label=auth; options="TABLE $(IFS=,; echo "${TABLES[*]}")"
    [[ "$scope" == --all ]] && { label=full; options=""; }
    out="backup/genesis-drop-${label}-${stamp}.h2.sql"
    java -cp "$jar" org.h2.tools.Script -url "jdbc:h2:file:$tmp/copy;MODE=MySQL;DATABASE_TO_LOWER=TRUE" \
      -user "${H2_USER:-sa}" -password "${H2_PASSWORD:-}" -script "$out" ${options:+-options "$options"}
    ;;
  *) usage ;;
esac

echo "Wrote $out ($(wc -c < "$out") bytes)"
grep -c "INSERT INTO" "$out" | xargs -I{} echo "INSERT statements: {}"
