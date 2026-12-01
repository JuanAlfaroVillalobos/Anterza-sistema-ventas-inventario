#!/bin/sh
# Verifica la salud de la aplicación (Actuator) y el espacio libre de la carpeta de backups.
# Se ejecuta con cron cada 5 minutos; termina con código 1 si algo está mal.
APP_URL="${APP_URL:-http://localhost:8080}"
BACKUP_DIR="${BACKUP_DIR:-./backups}"
ESTADO_ESPERADO='"status":"UP"'
CODIGO=0

RESPUESTA="$(curl -s --max-time 10 "${APP_URL}/actuator/health" || true)"
case "$RESPUESTA" in
    *"$ESTADO_ESPERADO"*) echo "$(date '+%F %T') INFO  aplicación UP" ;;
    *) echo "$(date '+%F %T') ERROR la aplicación no responde UP: ${RESPUESTA:-sin respuesta}"; CODIGO=1 ;;
esac

USO="$(df -P "$BACKUP_DIR" | awk 'NR==2 {gsub("%","",$5); print $5}')"
if [ -n "$USO" ] && [ "$USO" -ge 90 ]; then
    echo "$(date '+%F %T') WARN  disco de backups al ${USO}%"
    CODIGO=1
fi
exit $CODIGO
