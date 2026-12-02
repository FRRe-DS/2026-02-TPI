#!/usr/bin/env bash
# Un comando para la defensa, sin instalar Java ni Python.
set -euo pipefail
cd "$(dirname "$0")/.."
M4_IMAGE=ghcr.io/frre-ds/m4-g03@sha256:46f0f337691429d5d6d7db900fd201b1323af12b1576bd0d11b3236652d15d81
COMPOSE=(docker compose --env-file .env.defensa -f compose.yaml -f compose.defensa.yaml)

case "${1:-iniciar}" in
  iniciar|preparar)
    if [[ ! -s .env.defensa ]]; then
      (umask 077; docker run --rm --entrypoint python "$M4_IMAGE" -c \
        'import secrets; print("M3_TECH_SECRET=" + secrets.token_hex(24))' > .env.defensa.tmp)
      mv .env.defensa.tmp .env.defensa
    fi
    # Identidad técnica de M3 en el realm ds-2026-realm de la cátedra: cliente grupo-02 (rol conductores-be,
    # el que exige M4). Su secreto se lee del realm por stdin, sin montar carpetas (funciona igual en Windows).
    if ! grep -q '^M3_TECH_CLIENT_SECRET=' .env.defensa; then
      docker run --rm -i --entrypoint python "$M4_IMAGE" -c \
        'import json,sys; c=[c for c in json.load(sys.stdin)["clients"] if c["clientId"]=="grupo-02"][0]; print("M3_TECH_CLIENT_SECRET="+c["secret"])' \
        < scripts/keycloak/ds-2026-realm.json >> .env.defensa
    fi
    if [[ "${1:-iniciar}" == preparar ]] || ! docker image inspect m3-defensa:local > /dev/null 2>&1; then
      "${COMPOSE[@]}" build m3-app
    fi
    "${COMPOSE[@]}" up -d --no-build --wait --wait-timeout 300
    "${COMPOSE[@]}" exec -T postgres psql -v ON_ERROR_STOP=1 -U m3_user -d m3_db < scripts/seed-local.sql
    echo 'Listo. M3: http://localhost:3003 · DRIVER: m3-demo · OPERATOR: m3-operator'
    echo 'Guía y contraseñas de prueba: DEFENSA_TPI.md'
    ;;
  estado)
    "${COMPOSE[@]}" ps
    curl --fail --silent --show-error --max-time 5 http://localhost:8080/realms/ds-2026-realm/.well-known/openid-configuration > /dev/null
    echo 'M1 OK'
    curl --fail --silent --show-error --max-time 5 --write-out '\nM3 OK\n' http://localhost:3003/health/ready
    curl --fail --silent --show-error --max-time 5 --write-out '\nM4 OK\n' http://localhost:8004/health/ready
    "${COMPOSE[@]}" exec -T postgres pg_isready -U m3_user -d m3_db
    ;;
  logs) "${COMPOSE[@]}" logs -f --tail=30 m3-app m4 ;;
  parar) "${COMPOSE[@]}" stop ;;
  *) echo 'Uso: bash scripts/defensa.sh iniciar|preparar|estado|logs|parar' >&2; exit 1 ;;
esac
