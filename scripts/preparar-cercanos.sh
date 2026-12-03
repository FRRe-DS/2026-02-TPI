#!/usr/bin/env bash
# Agrega datos ficticios y usa la API de M3 para sincronizarlos con M4.
set -euo pipefail
cd "$(dirname "$0")/.."
M4_IMAGE=ghcr.io/frre-ds/m4-g03@sha256:46f0f337691429d5d6d7db900fd201b1323af12b1576bd0d11b3236652d15d81

docker exec -i m3_postgres psql -v ON_ERROR_STOP=1 -U m3_user -d m3_db < scripts/seed-cercanos.sql

# Las credenciales son las de prueba ya incluidas en el realm local; no se imprimen.
docker run --rm -i --network m3_network \
  -v "$PWD/scripts/keycloak/realm-m3-local.json:/input/realm.json:ro" \
  --entrypoint python "$M4_IMAGE" - <<'PY'
import hashlib, json, urllib.error, urllib.parse, urllib.request, uuid

with open('/input/realm.json') as file:
    realm = json.load(file)
operator = next(user for user in realm['users'] if user.get('username') == 'm3-operator')
password = next(item['value'] for item in operator['credentials'] if item.get('type') == 'password')
form = urllib.parse.urlencode({'grant_type': 'password', 'client_id': 'm3-web-client',
                               'username': 'm3-operator', 'password': password}).encode()
try:
    with urllib.request.urlopen('http://keycloak:8080/realms/ds-2026-realm/protocol/openid-connect/token', form, timeout=10) as response:
        token = json.load(response)['access_token']
    for number in range(1, 7):
        driver = f'd3000000-0000-4000-8000-{number:012d}'
        vehicle = str(uuid.UUID(hashlib.md5((driver + ':vehicle').encode()).hexdigest()))
        # Reenviar los cambios permite recuperar el estado si se reinició el Redis de M4.
        for state in ('CONECTADO', 'DISPONIBLE'):
            body = json.dumps({'estado': state, 'id_vehiculo_activo': vehicle}).encode()
            request = urllib.request.Request(f'http://m3-app:3003/api/v1/conductores/{driver}/estado',
                                             data=body, method='PATCH',
                                             headers={'Authorization': 'Bearer ' + token, 'Content-Type': 'application/json'})
            with urllib.request.urlopen(request, timeout=10) as response:
                if state == 'DISPONIBLE':
                    print(f'Conductor de prueba {number}: disponible (HTTP {response.status})')
except urllib.error.HTTPError as error:
    raise SystemExit(f'No se pudieron preparar todos los conductores: HTTP {error.code}. Revisá M1 y M3.') from None
except (OSError, ValueError, KeyError, StopIteration):
    raise SystemExit('No se pudieron preparar los conductores: revisá que M1 y M3 estén encendidos y usen el realm local de prueba.') from None
PY

echo 'Listo. Esperá unos segundos para que M3 sincronice disponibilidad y ubicación con M4.'
