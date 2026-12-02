# Resultados de k6 — M3 Grupo 02

Pruebas de carga de la API de M3 (RNF-16). Cómo ejecutarlas: [README.md](README.md). Los resúmenes JSON
de cada escenario están en `resultados/`; las métricas crudas (`*-metricas.csv`) no se versionan porque
pesan decenas de MB y se regeneran al ejecutar.

## Comparación de escenarios (latencias en ms)

| Escenario | VUs | Solicitudes | req/s | Error HTTP | p50 | p95 | p99 |
|---|---:|---:|---:|---:|---:|---:|---:|
| humo | 5 | 160 | 4.42 | 0.00 % | 12.61 | 122.80 | 183.49 |
| base | 50 | 2701 | 15.12 | 8.70 % | 194.28 | 15000.25 | 15002.39 |
| intermedio | 100 | 2557 | 14.40 | 13.61 % | 872.02 | 15000.88 | 15004.45 |
| alto | 500 | 6211 | 31.68 | 75.78 % | 14997.54 | 15001.40 | 15006.10 |
| extremo | 1000 | 11442 | 53.59 | 88.47 % | 14997.25 | 15001.74 | 15007.13 |

## Escenario humo

- **Escenario:** `humo` (5 VUs objetivo)
- **API evaluada:** `http://m3-app:3003/api/v1`
- **Duracion total:** 36.2 s
- **Solicitudes totales:** 160 (4.42 req/s)
- **Mix observado (objetivo 70/20/10):** GET 99 (71.7 %) · PATCH 29 (21.0 %) · POST 10 (7.2 %)
- **Tasa de error HTTP:** 0.00 % (429 Rate Limit: 0 | 5xx/Red: 0)

### Latencias globales (`http_req_duration`, ms)

| Promedio | Mediana (p50) | p90 | p95 | p99 | Maximo |
|---:|---:|---:|---:|---:|---:|
| 31.74 | 12.61 | 94.09 | 122.80 | 183.49 | 495.91 |

### Latencias por operacion M3 (ms)

| Operacion | Promedio | p90 | p95 | p99 | Maximo |
|---|---:|---:|---:|---:|---:|
| GET /conductores?estado=DISPONIBLE&habilitado=true | 114.45 | 176.09 | 181.18 | 185.49 | 186.60 |
| GET /conductores/{id}/estado | 7.94 | 9.93 | 10.16 | 12.70 | 14.50 |
| GET /conductores/{id} | 12.10 | 15.37 | 17.70 | 26.84 | 30.73 |
| PATCH /conductores/{id}/estado | 26.31 | 32.82 | 37.30 | 72.42 | 84.96 |
| POST /drivers (alta) | 15.08 | 23.43 | 26.21 | 28.42 | 28.98 |

## Escenario base

- **Escenario:** `base` (50 VUs objetivo)
- **API evaluada:** `http://m3-app:3003/api/v1`
- **Duracion total:** 178.7 s
- **Solicitudes totales:** 2701 (15.12 req/s)
- **Mix observado (objetivo 70/20/10):** GET 1864 (69.6 %) · PATCH 540 (20.2 %) · POST 275 (10.3 %)
- **Tasa de error HTTP:** 8.70 % (429 Rate Limit: 0 | 5xx/Red: 235)

### Latencias globales (`http_req_duration`, ms)

| Promedio | Mediana (p50) | p90 | p95 | p99 | Maximo |
|---:|---:|---:|---:|---:|---:|
| 1772.98 | 194.28 | 10797.84 | 15000.25 | 15002.39 | 15040.84 |

### Latencias por operacion M3 (ms)

| Operacion | Promedio | p90 | p95 | p99 | Maximo |
|---|---:|---:|---:|---:|---:|
| GET /conductores?estado=DISPONIBLE&habilitado=true | 10882.15 | 15001.94 | 15003.19 | 15014.29 | 15040.84 |
| GET /conductores/{id}/estado | 186.72 | 413.76 | 573.91 | 892.00 | 1368.24 |
| GET /conductores/{id} | 314.09 | 685.21 | 871.02 | 1390.10 | 1579.23 |
| PATCH /conductores/{id}/estado | 221.54 | 483.41 | 598.84 | 815.03 | 1285.34 |
| POST /drivers (alta) | 128.26 | 279.31 | 339.57 | 525.52 | 709.94 |

## Escenario intermedio

- **Escenario:** `intermedio` (100 VUs objetivo)
- **API evaluada:** `http://m3-app:3003/api/v1`
- **Duracion total:** 177.5 s
- **Solicitudes totales:** 2557 (14.40 req/s)
- **Mix observado (objetivo 70/20/10):** GET 1744 (68.8 %) · PATCH 527 (20.8 %) · POST 264 (10.4 %)
- **Tasa de error HTTP:** 13.61 % (429 Rate Limit: 0 | 5xx/Red: 348)

### Latencias globales (`http_req_duration`, ms)

| Promedio | Mediana (p50) | p90 | p95 | p99 | Maximo |
|---:|---:|---:|---:|---:|---:|
| 4791.32 | 872.02 | 14997.32 | 15000.88 | 15004.45 | 15033.68 |

### Latencias por operacion M3 (ms)

| Operacion | Promedio | p90 | p95 | p99 | Maximo |
|---|---:|---:|---:|---:|---:|
| GET /conductores?estado=DISPONIBLE&habilitado=true | 12612.53 | 15002.66 | 15004.85 | 15012.54 | 15033.68 |
| GET /conductores/{id}/estado | 3196.98 | 11401.11 | 12426.40 | 14777.47 | 15004.43 |
| GET /conductores/{id} | 3809.82 | 12273.77 | 13205.97 | 15001.84 | 15009.68 |
| PATCH /conductores/{id}/estado | 3473.73 | 11845.79 | 12979.79 | 14976.46 | 15001.83 |
| POST /drivers (alta) | 3128.90 | 10728.43 | 12564.66 | 14944.85 | 15001.55 |

## Escenario alto

- **Escenario:** `alto` (500 VUs objetivo)
- **API evaluada:** `http://m3-app:3003/api/v1`
- **Duracion total:** 196.0 s
- **Solicitudes totales:** 6211 (31.68 req/s)
- **Mix observado (objetivo 70/20/10):** GET 4351 (70.3 %) · PATCH 1233 (19.9 %) · POST 605 (9.8 %)
- **Tasa de error HTTP:** 75.78 % (429 Rate Limit: 0 | 5xx/Red: 4707)

### Latencias globales (`http_req_duration`, ms)

| Promedio | Mediana (p50) | p90 | p95 | p99 | Maximo |
|---:|---:|---:|---:|---:|---:|
| 11708.40 | 14997.54 | 15000.82 | 15001.40 | 15006.10 | 15021.00 |

### Latencias por operacion M3 (ms)

| Operacion | Promedio | p90 | p95 | p99 | Maximo |
|---|---:|---:|---:|---:|---:|
| GET /conductores?estado=DISPONIBLE&habilitado=true | 14212.21 | 15001.24 | 15002.56 | 15009.69 | 15020.36 |
| GET /conductores/{id}/estado | 11085.01 | 15000.79 | 15001.29 | 15004.93 | 15019.53 |
| GET /conductores/{id} | 11639.22 | 15000.76 | 15001.21 | 15004.02 | 15014.29 |
| PATCH /conductores/{id}/estado | 11208.70 | 15000.75 | 15001.30 | 15006.22 | 15021.00 |
| POST /drivers (alta) | 11349.00 | 15000.73 | 15001.22 | 15005.93 | 15019.67 |

## Escenario extremo

- **Escenario:** `extremo` (1000 VUs objetivo)
- **API evaluada:** `http://m3-app:3003/api/v1`
- **Duracion total:** 213.5 s
- **Solicitudes totales:** 11442 (53.59 req/s)
- **Mix observado (objetivo 70/20/10):** GET 7971 (69.8 %) · PATCH 2264 (19.8 %) · POST 1185 (10.4 %)
- **Tasa de error HTTP:** 88.47 % (429 Rate Limit: 0 | 5xx/Red: 10123)

### Latencias globales (`http_req_duration`, ms)

| Promedio | Mediana (p50) | p90 | p95 | p99 | Maximo |
|---:|---:|---:|---:|---:|---:|
| 12620.24 | 14997.25 | 15000.90 | 15001.74 | 15007.13 | 15052.87 |

### Latencias por operacion M3 (ms)

| Operacion | Promedio | p90 | p95 | p99 | Maximo |
|---|---:|---:|---:|---:|---:|
| GET /conductores?estado=DISPONIBLE&habilitado=true | 13921.75 | 15001.29 | 15002.90 | 15008.68 | 15032.29 |
| GET /conductores/{id}/estado | 12360.86 | 15000.89 | 15001.81 | 15006.84 | 15052.87 |
| GET /conductores/{id} | 12481.93 | 15000.85 | 15001.49 | 15005.84 | 15018.72 |
| PATCH /conductores/{id}/estado | 12520.76 | 15000.76 | 15001.33 | 15006.12 | 15019.04 |
| POST /drivers (alta) | 12282.29 | 15000.83 | 15001.33 | 15007.12 | 15025.24 |
