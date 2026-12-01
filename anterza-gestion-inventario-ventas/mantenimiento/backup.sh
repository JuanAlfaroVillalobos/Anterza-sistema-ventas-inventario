#!/bin/sh
# Backup de la base de datos de FarmaControl (comprimido y verificado).
# Variables: DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD, BACKUP_DIR (por defecto ./backups), RETENCION_DIAS (por defecto 7)
set -eu
(set -o pipefail) 2>/dev/null && set -o pipefail

DB_HOST="${DB_HOST:-localhost}"
DB_PORT="${DB_PORT:-3306}"
DB_NAME="${DB_NAME:-farmacia_anterza}"
BACKUP_DIR="${BACKUP_DIR:-./backups}"
RETENCION_DIAS="${RETENCION_DIAS:-7}"
FECHA="$(date +%Y%m%d_%H%M%S)"
ARCHIVO="${BACKUP_DIR}/farmacontrol_${FECHA}.sql.gz"

mkdir -p "$BACKUP_DIR"
echo "$(date '+%F %T') INFO  inicio de backup -> ${ARCHIVO}"

# --single-transaction: copia consistente sin bloquear las ventas
if ! mysqldump --ssl-mode=DISABLED -h "$DB_HOST" -P "$DB_PORT" -u "$DB_USER" -p"$DB_PASSWORD" \
        --single-transaction --routines --triggers "$DB_NAME" | gzip > "$ARCHIVO"; then
    echo "$(date '+%F %T') ERROR el backup falló"
    rm -f "$ARCHIVO"
    exit 1
fi

# Verificación: el archivo comprimido debe estar íntegro y no estar vacío
gzip -t "$ARCHIVO"
TAMANO="$(wc -c < "$ARCHIVO")"
if [ "$TAMANO" -lt 500 ]; then
    echo "$(date '+%F %T') ERROR el backup quedó demasiado pequeño (${TAMANO} bytes)"
    rm -f "$ARCHIVO"
    exit 1
fi
echo "$(date '+%F %T') INFO  backup correcto (${TAMANO} bytes)"

# Retención: borra los backups con más de RETENCION_DIAS días
BORRADOS="$(find "$BACKUP_DIR" -name 'farmacontrol_*.sql.gz' -mtime +"$RETENCION_DIAS" -print -delete | wc -l)"
echo "$(date '+%F %T') INFO  backups antiguos eliminados: ${BORRADOS}"
