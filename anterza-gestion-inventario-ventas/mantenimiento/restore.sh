#!/bin/sh
# Restaura la base de datos desde un backup .sql.gz
# Uso:  restore.sh ./backups/farmacontrol_YYYYMMDD_HHMMSS.sql.gz
# ATENCIÓN: reemplaza los datos actuales de la base.
set -eu

if [ $# -ne 1 ] || [ ! -f "$1" ]; then
    echo "Uso: restore.sh <archivo.sql.gz>" >&2
    exit 1
fi

DB_HOST="${DB_HOST:-localhost}"
DB_PORT="${DB_PORT:-3306}"
DB_NAME="${DB_NAME:-farmacia_anterza}"

gzip -t "$1"
echo "$(date '+%F %T') INFO  restaurando $1 en ${DB_NAME}"
gunzip -c "$1" | mysql --ssl-mode=DISABLED -h "$DB_HOST" -P "$DB_PORT" -u "$DB_USER" -p"$DB_PASSWORD" "$DB_NAME"
echo "$(date '+%F %T') INFO  restauración terminada"
