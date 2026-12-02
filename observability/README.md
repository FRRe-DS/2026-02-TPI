# Observabilidad de M3 · Grupo 02 · Equipo 2

Cierre provisional: **23/11/2026**, UTN FRRe. Rama `devops/observabilidad` del repositorio `FRRe-DS/2026-02-TPI`, basada en `main` verificado en `e3104f2` al comenzar. Implementación revisada para su commit local; sin push ni PR.

**Estado:** métricas y trazas recibidas y verificadas en Grafana Cloud; dashboard importado. Se observaron 2 altas exitosas acumuladas, 6 actualizaciones locales exitosas acumuladas y Gauge 0. No se validó disponibilidad efectiva ni un escenario positivo sincronizado con M4. No se ejecutó k6 ni se desplegó M3 en cloud.

Este README reúne la operación, las consultas y las evidencias. Los resultados de carga están en [perf/k6/RESULTADOS.md](../perf/k6/RESULTADOS.md).

## Arquitectura

```text
Navegador / cliente de prueba
          │ HTTP
          ▼
M3: Spring Boot 3.3.4 / Java 21
 ├─ Java Agent: spans HTTP, JDBC, métricas HTTP/JVM y logs de Logback
 ├─ RequestTimingFilter: instante de recepción HTTP
 └─ DriverMetricsAspect: histogramas alrededor de casos de uso y commit
          │ OTLP HTTP/protobuf, red interna Docker, puerto 4318
          ▼
Collector Contrib
 ├─ OTLP → memory_limiter → batch → exportador de Cloud
 └─ SQL Query Receiver (60 s) → vista agregada de PostgreSQL
          │ HTTPS OTLP HTTP/protobuf
          ▼
Grafana Cloud: Mimir (métricas), Tempo (trazas), Loki (logs), dashboard
```

M3 es dueño de PostgreSQL. El Collector se conecta con `m3_otel`, que sólo puede leer la vista `observability.available_drivers`; no puede consultar perfiles ni documentos individuales. El SQL vive fuera de Flyway y se prepara con `setup-local.py` después de las migraciones.

La instrumentación manual está en `adapter/observability`; no se cambiaron reglas de dominio ni casos de uso. Se añadieron API OpenTelemetry y AOP; el SDK de prueba sólo tiene alcance test. En ejecución el Java Agent administra el SDK y la exportación. Sin agente, las llamadas de la API son no-op.

## Componentes y configuración

| Componente | Configuración |
| --- | --- |
| Java Agent | 2.34.0, incluido en Dockerfile; SHA-256 comprobado al construir; legible por el usuario no privilegiado de M3. |
| API OpenTelemetry | 1.44.1, versiones alineadas en Maven. |
| Collector | Imagen Contrib 0.140.0 fijada; el binario se identifica como 0.140.1. SQL Query Receiver con métricas alpha: volver a validar al actualizar. |
| Transporte M3 → Collector | `http://otel-collector:4318`, HTTP/protobuf. OTLP no se publica al host. |
| Métricas Java | Exportación cada 30 s. `service.name=m3-drivers-vehicles`, namespace `utn-frre`, entorno `local`. |
| Muestreo | `parentbased_always_on`, diagnóstico local; revisar para carga. |
| Procesamiento | Límite de memoria de 128 MiB, margen 32 MiB, comprobación 1 s, batch 5 s. No equivale a un límite Docker de memoria. |
| Cloud | `collector-grafana.yaml`: TLS, gzip, timeout 15 s, reintentos hasta 300 s y cola en memoria de 1000 solicitudes. La cola no persiste al reiniciar. |
| Salida local | Prometheus en `127.0.0.1:9464/metrics`. El modo local usa debug detallado; el overlay Cloud lo reemplaza por OTLP. |
| Logs | `OTEL_LOGS_EXPORTER=otlp`: el agente captura Logback y exporta cada línea con `trace_id`, `span_id` y `severity_text`. Pipeline `logs` del Collector → Loki (Cloud: `/v1/logs`; local: `loki:3100/otlp`). La consola se mantiene y muestra `trace_id` (`LOGGING_PATTERN_LEVEL`). El token de Cloud necesita `logs:write`. |

Stack: [Grafana del Equipo 2](https://giantbarracuda2583.grafana.net).
Endpoint base OTLP: `https://otlp-gateway-prod-sa-east-1.grafana.net/otlp`.
El exportador agrega `/v1/metrics` y `/v1/traces`. La credencial sólo se configura localmente; nunca en este documento ni en la imagen.

## Modo híbrido local + Cloud

Para ver la misma ejecución en Grafana local y en Grafana Cloud, usar el overlay híbrido. El Collector exporta a Prometheus/Tempo locales y, en paralelo, a Mimir/Tempo de Grafana Cloud por OTLP.

```bash
docker compose --env-file .env.observability.local --env-file .env.grafana.local \
  -f compose.yaml -f observability/compose.observability.yaml -f observability/compose.grafana-hybrid.yaml up -d --build
```

Archivos: `observability/compose.grafana-hybrid.yaml` y `observability/collector-hybrid.yaml`. La etiqueta `deployment.environment.name` se parametriza con `OTEL_DEPLOYMENT_ENV` (por defecto `local`; en híbrido usar `local-benja` para separar series en Cloud). No usar junto con `observability/compose.grafana.yaml` ni `observability/compose.grafana-local.yaml`.

## Las tres métricas de la bitácora

Se conservan las métricas seleccionadas con Desarrollo; los indicadores HTTP/JVM son adicionales.

| Definición de negocio | Nombre OTLP / nombre Prometheus | Tipo y unidad | Fuente y utilidad |
| --- | --- | --- | --- |
| Cantidad de conductores disponibles y habilitados | `m3.drivers.available` / `m3_drivers_available` | Gauge, `{driver}` | Consulta SQL agregada cada 60 s. Permite observar disminuciones del conjunto elegible. |
| Tiempo para dar de alta de conductor | `m3.driver.registration.duration` / `m3_driver_registration_duration_seconds` | Histograma, `s` | `CreateDriverProfileUseCase.execute`: recepción HTTP hasta retorno posterior al commit. Permite detectar demoras en registro y base de datos. |
| Tiempo de actualización del estado operativo del conductor | `m3.driver.operational_state.update.duration` / `m3_driver_operational_state_update_duration_seconds` | Histograma, `s` | `RequestAvailabilityService.execute`: recepción HTTP hasta registro local de intención, auditoría, outbox e idempotencia. Ayuda a detectar demoras locales en el registro de estados. |

### Condiciones y límites del Gauge

La vista exige simultáneamente:

- Conductor APPROVED y vehículo propio APPROVED seleccionado por la intención.
- `connected=true`, `available=true`, estado APPLIED y versiones aplicada/deseada iguales.
- Licencia, seguro y cédula actuales, aprobados y vigentes; licencia compatible con el tipo de servicio.

La aprobación histórica no basta si venció la documentación. El resultado es global por base; usar un recolector SQL por base y no sumarlo por réplica de M3. El rol tiene lectura por defecto, una conexión y timeout de consulta de 5 s.

**0 es un valor válido**, no una prueba de caída de M4. PENDING, RETRYING y FAILED quedan excluidos; al iniciar la última validación había dos intenciones FAILED. Un error de consulta no se convierte en cero: comprobar logs, frescura del dato y estados. La vista no consulta M4 ni excluye por sí sola los viajes guardados en memoria en M3: APPLIED confirma la intención sincronizada, no disponibilidad efectiva posterior durante un viaje. La validación positiva completa sigue pendiente.

### Condiciones y límites de las duraciones

El filtro captura la recepción antes de seguridad y validación. Sólo se registra el histograma si se llega a invocar el caso de uso; rechazos anteriores permanecen en métricas HTTP técnicas. AOP envuelve el interceptor transaccional del alta; las pruebas verifican que un commit fallido nunca quede como éxito. La disponibilidad usa transacciones internas que terminan antes de retornar.

Etiquetas de baja cardinalidad: `outcome=success|error`, `entry_point=http|usecase`. Las llamadas fuera de HTTP se miden desde el caso de uso. Los replays idempotentes de disponibilidad no generan otra observación; los errores quedan separados de los éxitos. No se usan nombres ni IDs de conductores como etiquetas. Los límites de buckets solicitados van de 1 ms a 10 s; comprobar los límites exportados, porque la API los expresa como una recomendación.

La actualización termina en persistencia **local**: no incluye entrega asíncrona, reintentos de M4 ni transiciones de viajes en memoria. HTTP 202 no equivale a APPLIED. Es una cobertura parcial de la sincronización operativa, documentada para coordinar con Desarrollo; no se reemplaza por otra métrica.

## Logs y correlación con trazas

Los logs se exportan sin cambiar código: el Java Agent instrumenta el appender de Logback. Cada registro llega a Loki con `service_name=m3-drivers-vehicles` como label y `trace_id`, `span_id` y `severity_text` como structured metadata (no labels, para no aumentar la cardinalidad). Los mensajes contienen IDs técnicos (UUID) y estados, no DNI ni emails; revisar antes de agregar logs con datos personales.

Uso para investigar un error: los no controlados se registran en `GlobalRestExceptionHandler` con `correlationId` y stack trace. Desde el panel *Logs WARN / ERROR* se abre la línea, se toma su `trace_id` y se abre la traza en Tempo (en el stack local hay enlaces directos en ambos sentidos). El dashboard agrega *Logs por nivel*, *Logs WARN / ERROR* y *Logs de la aplicación*.

## Indicadores técnicos

`http.server.request.duration` aporta conteo, duración y estados HTTP. Las métricas JVM incluyen CPU, memoria, GC y threads. Son recursos del proceso/JVM, no del host, PostgreSQL, Keycloak ni del contenedor completo. Mantener esa distinción al comparar k6 con límites de infraestructura.

## Referencias

- [Consigna TPI](https://docs.google.com/document/d/1mScU5ACgixtbmfZBUc9zhQpp0omj73Q8TBXD0pNfNaA/edit).
- [Bitácora del Equipo 2](https://docs.google.com/document/d/1rGEXLKnms0JMCpG0F0XfXxd67Kti6LvWIBb2OxtX5o0/edit), sección Métricas del módulo.
- [Java Agent](https://opentelemetry.io/docs/zero-code/java/agent/).
- [SQL Query Receiver de la versión fijada](https://github.com/open-telemetry/opentelemetry-collector-contrib/tree/v0.140.0/receiver/sqlqueryreceiver).
- [OTLP de Grafana Cloud](https://grafana.com/docs/grafana-cloud/send-data/otlp/send-data-otlp/).

## Operación y recuperación · Grupo 02

### Requisitos y primer arranque

PowerShell en la raíz `2026-02-TPI`, Docker Desktop con motor Linux y Python 3. El script de operaciones requiere `requests`. No hace falta un JDK local para ejecutar la imagen o las pruebas Docker. Los puertos locales son 3003 (M3), 8080 (Keycloak), 5432 (PostgreSQL) y 9464 (diagnóstico del Collector). No iniciar simultáneamente otro proyecto que use los mismos puertos o nombres.

```powershell
docker compose up -d --build
python observability/setup-local.py
.\observability\Set-GrafanaCredentials.ps1
```

Esperar a que `/health/ready` responda 200 antes de ejecutar setup: la vista depende de Flyway. El script prepara rol/vista en una base existente y genera una clave aleatoria. La configuración privada está en `.env.observability.local` y `.env.grafana.local`, ignorados por Git y excluidos de Docker. No imprimir ni adjuntar esos archivos. El script PowerShell solicita la credencial de Cloud de forma oculta; `-Force` permite reemplazarla explícitamente. No se necesitan variables permanentes de Windows.

| Variable local | Consumidor |
| --- | --- |
| `OTEL_SQL_PASSWORD` | Receptor SQL del Collector. Generada por setup. |
| `GRAFANA_OTLP_ENDPOINT` | Exportador Cloud. Endpoint base del stack. |
| `GRAFANA_OTLP_AUTH` | Material privado de autenticación del exportador; generado por PowerShell. |

Los archivos de ejemplo sólo son plantillas. El script de credenciales incorpora el usuario OTLP del stack; si cambia de stack, revisar el parámetro InstanceId. No utilizar la URL de la interfaz Grafana como endpoint OTLP.

### Levantar y comprobar

Para reducir errores al repetir comandos, definir en cada nueva terminal:

```powershell
$otelCompose = @('--env-file', '.env.observability.local', '--env-file', '.env.grafana.local', '-f', 'compose.yaml', '-f', 'observability/compose.observability.yaml', '-f', 'observability/compose.grafana.yaml')
docker compose @otelCompose up -d --build
docker compose @otelCompose ps
docker compose @otelCompose logs --tail 60 otel-collector
curl.exe -i http://localhost:3003/health/live
curl.exe -i http://localhost:3003/health/ready
curl.exe -i http://localhost:3003/api/v1/drivers
```

Salud: 200. API sin token: 401. Para validar los archivos antes del arranque:

```powershell
docker compose @otelCompose run --rm --no-deps otel-collector validate --config=/etc/otelcol-contrib/config.yaml --config=/etc/otelcol-contrib/sql.yaml --config=/etc/otelcol-contrib/grafana.yaml
```

No ejecutar la impresión completa de la configuración interpolada al compartir evidencias. Los logs también deben revisarse antes de publicarlos. El endpoint local 9464 demuestra recepción en el Collector, no ingesta en Cloud; comprobar Explore y Tempo.

Para diagnóstico sin Cloud, usar sólo `compose.yaml` y `observability/compose.observability.yaml`, con `--env-file .env.observability.local`. Ese modo activa salida debug detallada; evitarlo durante carga. No mezclar ambos modos sin revisar qué archivos Compose se están pasando.

### Keycloak y dependencias

Realm local `ds-2026-realm`, cliente público `m3-web-client`, PKCE, método de cliente sin secreto. El issuer público es estable en `http://localhost:8080`; token, certificados y userinfo usan `keycloak:8080` desde M3. El mapper local agrega la audiencia `account` al token de acceso.

Se corrigieron el client-id vacío de Compose, direcciones internas incorrectas, inconsistencia del issuer y ausencia de audiencia. La dependencia service_started no comprueba que Keycloak ya esté listo: esperar su arranque antes de autenticar. La robustez del validador frente a tokens sin audiencia sigue como hallazgo de Desarrollo (puede devolver 500); no se cambió su lógica.

Las URL locales de M4/M6 deben adaptarse al entorno acordado. Dentro de un contenedor, localhost apunta a ese contenedor. Validar rutas y credenciales técnicas con los equipos responsables antes del escenario positivo de disponibilidad.

### Operaciones sintéticas

```powershell
python observability/smoke-business.py --account m3-alta-prueba-2
python observability/smoke-business.py --account m3-demo --registration-only
```

Sólo admite cuentas sintéticas declaradas en el realm. El primer comando guarda tres solicitudes distintas de desconexión, repite una clave y exige rechazo 422 al intentar conectar un perfil pendiente. Puede crear un vehículo pendiente si falta. Conserva datos de prueba; no aprueba documentación ni simula M4. Las pausas de exportación no están incluidas en las duraciones de M3.

El segundo sólo intenta el alta. **Las cuentas de prueba usadas ya tienen perfil**: repetir da 409 y no crea una nueva observación exitosa. Para otra alta:

1. Crear en Keycloak local una identidad ficticia nueva (p. ej. `tpi-otel-alta-<fecha>-01`), rol DRIVER y contraseña de prueba no temporal, sin permisos administrativos.
2. En ventana privada abrir `http://localhost:3003/oauth2/authorization/keycloak`, iniciar sesión y entrar a `/ui/register`.
3. Registrar un nombre ficticio. El perfil debe quedar PENDING. Esperar 60-90 s y consultar el contador de éxito.

No borrar perfiles ni alterar identidades para aumentar el conteo. Guardar la hora y el Trace ID; el script escribe snapshots y resultados sin secretos en `.local/evidence-<fecha-hora>/`.

Para una transición positiva: preparar conductor, vehículo y documentación aprobados mediante los flujos normales y coordinar M4. En `/ui/availability` probar conectado/disponible, conectado/no disponible y desconectado/no disponible con claves nuevas. Un 202 sólo confirma registro local. Verificar estado APPLIED y versiones iguales antes de interpretar el Gauge. No enviar disponibilidad de cuentas reales ni crear viajes para esta comprobación.

### Detener y retomar

Con la misma variable `$otelCompose`:

```powershell
docker compose @otelCompose stop
docker compose @otelCompose start
```

Esto conserva los contenedores, PostgreSQL, el estado local de Keycloak y la configuración. Tras reiniciar esperar salud, realizar login y comprobar una métrica/traza nueva. Si cambian archivos o imagen, usar `up -d --build` en lugar de start. No es necesario detener nada ahora para cerrar la documentación.

Para recrear sólo el Collector después de cambiar su configuración:

```powershell
docker compose @otelCompose up -d --force-recreate otel-collector
```

La cola en memoria se pierde al reiniciarlo. No usar la eliminación de volúmenes para una parada normal. Un down sin eliminar volúmenes conserva PostgreSQL, pero elimina los contenedores; Keycloak no tiene volumen de datos y perderá cuentas creadas manualmente, reimportando sólo las del JSON. Los perfiles en PostgreSQL pueden entonces quedar sin su identidad local. Preferir stop/start y respaldar las identidades de prueba antes de recrear Keycloak.

Antes de pasar al Grupo 15, revisar sus puertos y nombres de contenedores; detener el Grupo 02 si hay conflicto. Mantener su carpeta y credenciales separadas. El pendiente con M4 no impide iniciar el diagnóstico del Grupo 15.

## Consultas reproducibles · métricas y Tempo

Fuente de métricas verificada: `grafanacloud-giantbarracuda2583-prom` (UID `grafanacloud-prom`). Fuente Tempo: `grafanacloud-giantbarracuda2583-traces` (UID `grafanacloud-traces`). Job: `utn-frre/m3-drivers-vehicles`. Los atributos incluyen service_name y deployment_environment_name=local.

Las consultas de ejemplo suponen sólo este entorno. Al agregar otro despliegue, filtrar también por entorno/instancia para no mezclar resultados. El Gauge es global por base: no sumarlo por réplica.

### Gauge y conteos acumulados

```promql
max(m3_drivers_available{job="utn-frre/m3-drivers-vehicles"})
```

```promql
sum(m3_driver_registration_duration_seconds_count{job="utn-frre/m3-drivers-vehicles",outcome="success",entry_point="http"})
```

```promql
sum(m3_driver_operational_state_update_duration_seconds_count{job="utn-frre/m3-drivers-vehicles",outcome="success",entry_point="http"})
```

Son conteos desde el arranque de las instancias, no solicitudes en una ventana. Pueden reiniciarse al recrear M3. Para una prueba con baseline existente usar increase sobre la ventana y contrastar con el cliente; la extrapolación de Prometheus puede producir valores fraccionarios y no inferir el primer evento de una serie recién creada.

### Duraciones de negocio (segundos)

Promedio de alta sobre ventana reciente:

```promql
sum(rate(m3_driver_registration_duration_seconds_sum{job="utn-frre/m3-drivers-vehicles",outcome="success",entry_point="http"}[5m]))
/
sum(rate(m3_driver_registration_duration_seconds_count{job="utn-frre/m3-drivers-vehicles",outcome="success",entry_point="http"}[5m]))
```

p95 de alta:

```promql
histogram_quantile(0.95, sum by (le) (rate(m3_driver_registration_duration_seconds_bucket{job="utn-frre/m3-drivers-vehicles",outcome="success",entry_point="http"}[5m])))
```

Promedio de actualización local:

```promql
sum(rate(m3_driver_operational_state_update_duration_seconds_sum{job="utn-frre/m3-drivers-vehicles",outcome="success",entry_point="http"}[5m]))
/
sum(rate(m3_driver_operational_state_update_duration_seconds_count{job="utn-frre/m3-drivers-vehicles",outcome="success",entry_point="http"}[5m]))
```

p95 de actualización local:

```promql
histogram_quantile(0.95, sum by (le) (rate(m3_driver_operational_state_update_duration_seconds_bucket{job="utn-frre/m3-drivers-vehicles",outcome="success",entry_point="http"}[5m])))
```

El JSON del dashboard usa `$__rate_interval` en lugar de [5m]. Para p50/p90/p99 sustituir 0.95 por 0.50/0.90/0.99. No promediar percentiles de réplicas: agregar buckets conservando le. Con tráfico escaso o tasas de count y sum en cero, el promedio no tiene valor y los paneles pueden mostrar sin datos. Verificar primero count/sum acumulados; no convertir esa ausencia a 0 ms.

Promedio acumulado de diagnóstico (no representa la ventana de tiempo seleccionada):

```promql
sum(m3_driver_registration_duration_seconds_sum{job="utn-frre/m3-drivers-vehicles",outcome="success"}) / sum(m3_driver_registration_duration_seconds_count{job="utn-frre/m3-drivers-vehicles",outcome="success"})
```

Para actualización sustituir el prefijo por `m3_driver_operational_state_update_duration_seconds`. Consultar outcome=error por separado; un 409 de alta no es un alta exitosa y un replay de disponibilidad no agrega un cambio nuevo.

### Indicadores técnicos

Throughput HTTP, incluyendo salud y login:

```promql
sum(rate(http_server_request_duration_seconds_count{job="utn-frre/m3-drivers-vehicles"}[5m]))
```

Latencia HTTP p95:

```promql
histogram_quantile(0.95, sum by (le) (rate(http_server_request_duration_seconds_bucket{job="utn-frre/m3-drivers-vehicles"}[5m])))
```

Porcentaje 5xx (sin tráfico no hay porcentaje significativo):

```promql
100 * (sum(rate(http_server_request_duration_seconds_count{job="utn-frre/m3-drivers-vehicles",http_response_status_code=~"5.."}[5m])) or vector(0)) / sum(rate(http_server_request_duration_seconds_count{job="utn-frre/m3-drivers-vehicles"}[5m]))
```

Separar 4xx esperados (401, 409, 422) de fallos inesperados. Bajo k6 filtrar por http_route la operación probada para excluir probes; conservar también el total técnico.

```promql
100 * avg(jvm_cpu_recent_utilization_ratio{job="utn-frre/m3-drivers-vehicles"})
sum(jvm_memory_used_bytes{job="utn-frre/m3-drivers-vehicles"})
```

CPU es promedio de utilización de los procesos JVM; memoria es suma de memoria JVM usada. No equivalen al uso completo del contenedor ni de toda la infraestructura.

### Tempo

En Explore elegir la fuente de trazas, rango de la prueba y TraceQL:

```traceql
{ resource.service.name = "m3-drivers-vehicles" }
```

Para una operación concreta, seleccionar Trace ID y pegar el ID guardado en operations.json. Un ID generado por el cliente no demuestra recepción; la validación requiere abrirlo en Tempo. Inspeccionar estado HTTP, spans SQL/JPA, INSERT/UPDATE y commit en la misma traza. Los workers pueden tener trazas separadas: no afirmar correlación extremo a extremo con M4 sin comprobar propagación.

Trazas verificadas: alta `82476cde9886429493cc5a9c910af601` (201, 18 spans) y disponibilidad `018610a47a63426c81dfff64af3ab9e2` (202, 43 spans). Hora local del 23/11/2026: 20:51:49 y 20:53:10 respectivamente (America/Buenos_Aires). Ampliar a ese intervalo al retomarlas; pueden caducar por retención. Los screenshots locales conservan la evidencia histórica. La duración HTTP de una traza y el histograma de negocio tienen límites distintos y no deben suponerse idénticos.

### Loki (logs)

Fuente: Loki del stack (Cloud: `grafanacloud-<stack>-logs`; local: `Loki (M3 Local)`). `service_name` es label; `trace_id`, `span_id` y `severity_text` son structured metadata, por eso se filtran después de `|`.

Todos los logs del servicio:

```logql
{service_name="m3-drivers-vehicles"}
```

Sólo advertencias y errores:

```logql
{service_name="m3-drivers-vehicles"} | severity_text=~"WARN|ERROR"
```

Logs de una traza concreta (pegar el Trace ID de Tempo):

```logql
{service_name="m3-drivers-vehicles"} | trace_id="82476cde9886429493cc5a9c910af601"
```

Volumen por nivel (panel *Logs por nivel*):

```logql
sum by (severity_text) (count_over_time({service_name="m3-drivers-vehicles"} [1m]))
```

Un error no controlado por `correlationId` (el valor que devuelve la respuesta de error):

```logql
{service_name="m3-drivers-vehicles"} |= "correlationId=<valor>"
```

Bajo k6, los timeouts del cliente (status 0) no generan logs ni 5xx en el servidor: si el panel de ERROR queda vacío mientras k6 marca errores, el problema es de saturación/espera, no de excepciones.

[Prometheus: funciones](https://prometheus.io/docs/prometheus/latest/querying/functions/). [Tempo: editor](https://grafana.com/docs/grafana/latest/datasources/tempo/query-editor/). [LogQL](https://grafana.com/docs/loki/latest/query/).

## Evidencias y resultados · 23/11/2026

### Validado directamente

| Evidencia | Resultado y alcance |
| --- | --- |
| Explore/Mimir | 2 observaciones acumuladas de altas exitosas y 6 de actualizaciones locales exitosas; no son totales garantizados para otro arranque. |
| Dashboard importado | Gauge 0 y datos de promedio/p95 para alta y actualización; indicadores HTTP y JVM recibidos. |
| Gauge | 0 según condiciones SQL; no se comprobó un conductor disponible efectivamente ni un valor positivo confirmado por M4. |
| Alta sintética | HTTP 201; traza con 18 spans, SELECT/INSERT en drivers y commit. |
| Disponibilidad sintética | HTTP 202; traza con 43 spans, consultas, intención, auditoría, outbox, idempotencia, UPDATE y commit. |
| Idempotencia y rechazo | En la segunda tanda: incremento de 3 éxitos, no 4, pese al replay; una conexión no habilitada produjo 422 y una observación de error. |
| Datos | Cuentas sintéticas declaradas; se conservaron perfiles/vehículos pendientes. No se cambiaron reglas de negocio ni se habilitó un conductor artificialmente. |

La verificación se realizó en la sesión del stack del Equipo 2. Los IDs enviados desde el cliente se buscaron y abrieron en Tempo; no se infirió recepción a partir del envío. Las duraciones HTTP observadas en esas trazas fueron 66.84 ms (alta) y 81.1 ms (actualización); no son el promedio/p95 del histograma ni resultados de carga.

### Enlaces históricos

Los enlaces siguientes fijan el intervalo del 23/11/2026, 20:35-21:00 de Buenos Aires, para evitar que un enlace relativo a la última hora quede vacío al retomar. Requieren sesión en el stack y están sujetos a su retención.

- [Dashboard del intervalo validado](https://giantbarracuda2583.grafana.net/d/m3-grupo02-observabilidad?from=1795476900000&to=1795478400000&timezone=browser).
- [Contadores de éxito en Explore](https://giantbarracuda2583.grafana.net/explore?schemaVersion=1&panes=%7B%22x7d%22%3A%7B%22datasource%22%3A%22grafanacloud-prom%22%2C%22queries%22%3A%5B%7B%22refId%22%3A%22A%22%2C%22expr%22%3A%22%7B__name__%3D~%5C%22m3_driver_.%2A_count%5C%22%2Coutcome%3D%5C%22success%5C%22%2Cjob%3D%5C%22utn-frre%2Fm3-drivers-vehicles%5C%22%7D%22%2C%22range%22%3Atrue%2C%22instant%22%3Atrue%2C%22datasource%22%3A%7B%22type%22%3A%22prometheus%22%2C%22uid%22%3A%22grafanacloud-prom%22%7D%2C%22editorMode%22%3A%22code%22%2C%22legendFormat%22%3A%22__auto%22%7D%5D%2C%22range%22%3A%7B%22from%22%3A%221795476900000%22%2C%22to%22%3A%221795478400000%22%7D%2C%22compact%22%3Afalse%7D%7D).
- [Traza 201 · 82476cde9886429493cc5a9c910af601](https://giantbarracuda2583.grafana.net/explore?schemaVersion=1&panes=%7B%22x7d%22%3A%7B%22datasource%22%3A%22grafanacloud-traces%22%2C%22queries%22%3A%5B%7B%22refId%22%3A%22A%22%2C%22datasource%22%3A%7B%22type%22%3A%22tempo%22%2C%22uid%22%3A%22grafanacloud-traces%22%7D%2C%22queryType%22%3A%22traceId%22%2C%22serviceMapUseNativeHistograms%22%3Afalse%2C%22query%22%3A%2282476cde9886429493cc5a9c910af601%22%7D%5D%2C%22range%22%3A%7B%22from%22%3A%221795476900000%22%2C%22to%22%3A%221795478400000%22%7D%2C%22compact%22%3Afalse%7D%7D).
- [Traza 202 · 018610a47a63426c81dfff64af3ab9e2](https://giantbarracuda2583.grafana.net/explore?schemaVersion=1&panes=%7B%22x7d%22%3A%7B%22datasource%22%3A%22grafanacloud-traces%22%2C%22queries%22%3A%5B%7B%22refId%22%3A%22A%22%2C%22datasource%22%3A%7B%22type%22%3A%22tempo%22%2C%22uid%22%3A%22grafanacloud-traces%22%7D%2C%22queryType%22%3A%22traceId%22%2C%22serviceMapUseNativeHistograms%22%3Afalse%2C%22query%22%3A%22018610a47a63426c81dfff64af3ab9e2%22%7D%5D%2C%22range%22%3A%7B%22from%22%3A%221795476900000%22%2C%22to%22%3A%221795478400000%22%7D%2C%22compact%22%3Afalse%7D%7D).

### Archivos guardados localmente

Las rutas parten de la raíz de `2026-02-TPI`. `.local/` está ignorado y no se incluye en el commit. [evidence-manifest.json](evidence-manifest.json) inventaría tamaño y SHA-256 para comprobar las copias; no incorpora secretos ni los archivos privados de entorno.

| Carpeta | Contenido |
| --- | --- |
| `.local/evidence-20261123-204157/` | `metrics-before.prom`, `metrics-after.prom`, `operations.json`, `validation-summary.json`, `durations.json`: primera tanda funcional, una alta y tres actualizaciones. |
| `.local/evidence-20261123-205147/` | Snapshots antes/después, `operations.json`, `cloud-verification.json`, `tempo-alta.jpg`, `cloud-histograms.jpg`, `dashboard-cloud.jpg`: segunda alta y comprobación directa de Cloud. |
| `.local/evidence-20261123-205307/` | Snapshots, `operations.json`, `counter-validation.json`, `tempo-disponibilidad.jpg`: otra tanda de disponibilidad y traza 202. |
| `.local/closure-20261123/` | `build.log`, `tests.log`, `runtime-checks.json`, `security-audit.json`, `static-checks.json`, `git-status.txt`: controles de cierre. |

- Captura del dashboard (archivo local, no versionado).
- Captura de contadores en Cloud (archivo local, no versionado).
- Captura de alta en Tempo (archivo local, no versionado).
- Captura de actualización en Tempo (archivo local, no versionado).

Estas capturas y snapshots están en esta máquina, no en un clon nuevo. Antes de la entrega final respaldar sólo las evidencias seleccionadas en la carpeta compartida del equipo, sin archivos privados de entorno ni logs sin revisar. El manifiesto no sustituye los archivos ni la retención de Cloud.

### Pendiente y límites

No se validaron: disponibilidad efectiva durante viajes; escenario positivo habilitado y APPLIED de la versión actual con M4; propagación/correlación asíncrona completa a M4; cargas k6, percentiles estadísticamente representativos, capacidad, saturación o resiliencia; despliegue cloud de M3 para la carga; exportación de logs a Loki.

Al iniciar la validación había dos intenciones FAILED; no se atribuyó la causa sólo al Gauge. Se observaron fallos DNS intermitentes del exportador durante la sesión y luego conectividad operativa e ingesta real: vigilar el canal durante k6. El validador JWT existente puede responder 500 ante audiencia ausente; se configuró el realm local para emitir la audiencia esperada y se dejó ese endurecimiento como pendiente de Desarrollo.

La integración con M4 debe coordinarse, pero no impide continuar con el Grupo 15. Los valores 2/6/0 y capturas son evidencias históricas de esta sesión, no una garantía de que el estado no cambió después.
