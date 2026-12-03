#!/usr/bin/env bash
# Llamadas a la API de M3 para mostrar en la defensa: seguridad, autorización, contrato con M4 y validaciones.
# Sólo consulta: no guarda nada en la base (el POST del paso 5 lo rechaza la validación antes de guardar).
# Requiere el entorno de la defensa levantado: bash scripts/defensa.sh preparar
set -euo pipefail
cd "$(dirname "$0")/.."

M3="${M3_BASE_URL:-http://localhost:3003}/api/v1"
TOKEN_URL="${KEYCLOAK_TOKEN_URL:-http://localhost:8080/realms/ds-2026-realm/protocol/openid-connect/token}"
OTRO_CONDUCTOR="e0000000-0000-0000-0000-000000000002"   # Mateo Gómez (seed): pendiente, no habilitado

titulo() { printf '\n\033[1;34m== %s\033[0m\n\033[2m%s\033[0m\n' "$1" "$2"; }
pausa() { [[ "${SIN_PAUSA:-}" == 1 ]] || read -r -p $'\n[Enter para seguir] ' _; }

# JSON legible si hay Python (python3 en Linux/Mac, py en Windows); si no, tal cual.
formatear() {
  local py
  for py in python3 py python; do
    if command -v "$py" > /dev/null 2>&1 && "$py" -c 'import sys' > /dev/null 2>&1; then
      "$py" -c 'import json,sys
data=sys.stdin.read()
try: print(json.dumps(json.loads(data), indent=2, ensure_ascii=False)[:1500])
except Exception: print(data[:1500])'
      return
    fi
  done
  cat
}

# Hace la llamada, muestra el código HTTP, los headers que importan y el cuerpo.
llamar() {
  local respuesta headers cuerpo codigo
  respuesta=$(curl -s -i "$@")
  headers=$(printf '%s' "$respuesta" | sed '/^\r\{0,1\}$/q')
  cuerpo=$(printf '%s' "$respuesta" | sed '1,/^\r\{0,1\}$/d')
  codigo=$(printf '%s' "$headers" | head -1 | awk '{print $2}')
  printf '\033[1mHTTP %s\033[0m\n' "$codigo"
  printf '%s\n' "$headers" | grep -iE '^(content-type|www-authenticate|etag|x-correlation-id):' || true
  printf '%s' "$cuerpo" | formatear
}

token() {
  curl -s "$TOKEN_URL" "$@" | sed -E 's/.*"access_token":"([^"]+)".*/\1/'
}

echo "Obteniendo tokens de M1 (Keycloak)..."
CONDUCTOR=$(token -d grant_type=password -d client_id=m3-web-client -d username=m3-driver --data-urlencode password=m3-driver-123)
SECRETO_M4=$(grep '^M4_CLIENT_SECRET=' .env.defensa | cut -d= -f2-)
M4=$(token -d grant_type=client_credentials -d client_id=grupo-03 --data-urlencode "client_secret=$SECRETO_M4")
YO=$(curl -s -H "Authorization: Bearer $CONDUCTOR" "$M3/me/driver" | sed -E 's/^\{"id":"([^"]+)".*/\1/')
echo "Conductor m3-driver: $YO"

titulo "1. Sin token: M3 rechaza la llamada" \
  "GET /drivers/{id}/vehicles sin Authorization -> 401, application/problem+json (RFC 9457)"
llamar "$M3/drivers/$YO/vehicles"
pausa

titulo "2. Con el token del conductor: sus propios vehículos (HU-04)" \
  "GET /drivers/{id}/vehicles con Bearer JWT -> 200"
llamar -H "Authorization: Bearer $CONDUCTOR" "$M3/drivers/$YO/vehicles"
pausa

titulo "3. El mismo conductor pide los vehículos de OTRO conductor" \
  "GET /drivers/$OTRO_CONDUCTOR/vehicles -> 403: sólo el dueño o un operador"
llamar -H "Authorization: Bearer $CONDUCTOR" "$M3/drivers/$OTRO_CONDUCTOR/vehicles"
pausa

titulo "4. M4 consulta a M3 con su propio token (contrato 3.0.1)" \
  "GET /conductores/{id}/estado con el token de grupo-03 (M4) -> 200, contrato común en español"
llamar -H "Authorization: Bearer $M4" "$M3/conductores/$OTRO_CONDUCTOR/estado"
pausa

titulo "5. Validación del contrato: licencia con datos vacíos" \
  "POST /drivers/{id}/documents con {} -> 400 VALIDATION_ERROR, campo por campo (no se guarda nada)"
llamar -X POST -H "Authorization: Bearer $CONDUCTOR" -H 'Content-Type: application/json' -d '{}' \
  "$M3/drivers/$YO/documents"

printf '\nListo.\n'
