#!/usr/bin/env bash
set -euo pipefail

# Uso:
#   bash perf/k6/ejecutar.sh [humo|base|intermedio|alto|extremo|todos]
# Si se pasa "todos", ejecuta secuencialmente base (50), intermedio (100), alto (500) y extremo (1000)
# con una pausa de enfriamiento de PAUSA_ENTRE_ESCENARIOS_SEG (default 25s) para exportar telemetria OTLP.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RAIZ="$(cd "$SCRIPT_DIR/../.." && pwd)"
ENV_FILE="$SCRIPT_DIR/.env.k6"
RESULTADOS_DIR="$SCRIPT_DIR/resultados"
MODO="${1:-base}"
PAUSA_ENTRE="${PAUSA_ENTRE_ESCENARIOS_SEG:-25}"

mkdir -p "$RESULTADOS_DIR"

if [ -f "$ENV_FILE" ]; then
  set -a
  # shellcheck disable=SC1090
  source "$ENV_FILE"
  set +a
fi

correr_uno() {
  local esc="$1"
  local csv_path="perf/k6/resultados/${esc}-metricas.csv"
  echo "=================================================================="
  echo "==> [$(date -Is)] Ejecutando escenario k6: $esc"
  echo "=================================================================="

  local rc=0
  if command -v k6 >/dev/null 2>&1 && [ "${USAR_DOCKER:-0}" != "1" ]; then
    (
      cd "$RAIZ"
      ESCENARIO="$esc" K6_OUT_DIR="perf/k6/resultados" k6 run --out "csv=$csv_path" perf/k6/main.js
    ) || rc=$?
  else
    # Si no se definio una URL remota (Cloud), conectarse directo por la red Docker m3_network
    # para evitar overhead o bloqueos del puente NAT de Docker Desktop / WSL2.
    local docker_net_args=()
    local api_url="${API_BASE_URL:-}"
    local kc_url="${KEYCLOAK_URL:-}"
    if [ -z "$api_url" ] || [[ "$api_url" == http://localhost:3003* ]]; then
      docker_net_args=(--network m3_network)
      api_url="http://m3-app:3003/api/v1"
      kc_url="http://keycloak:8080"
    fi

    docker run --rm \
      "${docker_net_args[@]}" \
      --user "$(id -u):$(id -g)" \
      -v "$RAIZ:/workspace" \
      -w /workspace \
      -e ESCENARIO="$esc" \
      -e K6_OUT_DIR="perf/k6/resultados" \
      -e API_BASE_URL="$api_url" \
      -e KEYCLOAK_URL="$kc_url" \
      -e KEYCLOAK_REALM="${KEYCLOAK_REALM:-ds-2025-realm}" \
      -e KEYCLOAK_CLIENT_ID="${KEYCLOAK_CLIENT_ID:-m3-web-client}" \
      -e KEYCLOAK_CLIENT_SECRET="${KEYCLOAK_CLIENT_SECRET:-}" \
      -e K6_USERNAME="${K6_USERNAME:-m3-operator}" \
      -e K6_PASSWORD="${K6_PASSWORD:-m3-operator-local}" \
      -e K6_ACCESS_TOKEN="${K6_ACCESS_TOKEN:-}" \
      -e SEED_CONDUCTOR_ID="${SEED_CONDUCTOR_ID:-a1f3c5d7-2b4e-4f60-8a91-3c5e7d9f0002}" \
      -e PAUSA_SEGUNDOS="${PAUSA_SEGUNDOS:-1}" \
      grafana/k6:0.55.0 run --out "csv=$csv_path" perf/k6/main.js || rc=$?
  fi
  # Codigo 99 = umbrales cruzados (informativo): el escenario se completo y sus resultados son validos.
  if [ "$rc" -eq 99 ]; then
    echo "==> AVISO: escenario $esc termino con umbrales cruzados (exit 99). Se conservan los resultados."
  elif [ "$rc" -ne 0 ]; then
    return "$rc"
  fi
}

if [ "$MODO" = "todos" ] || [[ "$MODO" == *,* ]]; then
  if [ "$MODO" = "todos" ]; then
    ESCENARIOS_LISTA=(base intermedio alto extremo)
  else
    IFS=',' read -r -a ESCENARIOS_LISTA <<< "$MODO"
  fi
  TOTAL="${#ESCENARIOS_LISTA[@]}"
  IDX=0
  for e in "${ESCENARIOS_LISTA[@]}"; do
    IDX=$((IDX + 1))
    correr_uno "$e"
    if [ "$IDX" -lt "$TOTAL" ] && [ "$PAUSA_ENTRE" -gt 0 ]; then
      echo "==> Enfriamiento y exportacion OTLP (${PAUSA_ENTRE}s) antes del siguiente escenario..."
      sleep "$PAUSA_ENTRE"
    fi
  done
else
  correr_uno "$MODO"
fi
