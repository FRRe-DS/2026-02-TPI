package ar.edu.utn.frre.m3.adapter.rest.contract;

import ar.edu.utn.frre.m3.application.solicitud.DriverOfferService;
import ar.edu.utn.frre.m3.application.solicitud.EstadoSolicitud;
import ar.edu.utn.frre.m3.application.solicitud.LoteOfertas;
import ar.edu.utn.frre.m3.application.solicitud.NuevaSolicitud;
import ar.edu.utn.frre.m3.application.solicitud.PuntoViaje;
import ar.edu.utn.frre.m3.application.solicitud.Solicitud;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Solicitudes (ofertas de viaje) del contrato M3 2.0.0:
 * <ul>
 *   <li>{@code POST /api/v1/conductores/{id_conductor}/solicitudes}: M5 entrega una oferta a un conductor (201).</li>
 *   <li>{@code GET /api/v1/conductores/{id_conductor}/solicitudes?estado=}: el conductor ve sus ofertas.</li>
 *   <li>{@code POST /api/v1/solicitudes/{id_solicitud}}: el conductor acepta o rechaza.</li>
 * </ul>
 * Más la ruta acordada con M5 el 29/11/2026 (aval de la cátedra y del Grupo 15), que no está en M3 2.0.0 y no lo modifica:
 * {@code POST /api/v1/solicitudes/ofertas/lotes} con el {@code LoteOfertasM3} de M5 1.5.3 (200).
 * Quién puede llamar a cada una lo decide {@code ContractAccessRules}; los errores, {@code ContractExceptionHandler}.
 */
@RestController
public class SolicitudesContractController {

    private static final Set<String> TIPOS_SERVICIO = Set.of("PASAJEROS", "ENVIOS");
    private final DriverOfferService offers;

    public SolicitudesContractController(DriverOfferService offers) {
        this.offers = offers;
    }

    @PostMapping("/api/v1/conductores/{idConductor}/solicitudes")
    public ResponseEntity<SolicitudJson> recibir(@PathVariable UUID idConductor, @RequestBody JsonNode body) {
        requireObject(body);
        String tipo = text(body, "tipo_servicio");
        if (!TIPOS_SERVICIO.contains(tipo)) throw new IllegalArgumentException("tipo_servicio debe ser PASAJEROS o ENVIOS.");
        var nueva = new NuevaSolicitud(uuid(body, "id_solicitud_m5"), uuid(body, "id_viaje"), null, tipo,
                punto(body, "origen"), punto(body, "destino"), instant(body, "vence_en"));
        return ResponseEntity.status(HttpStatus.CREATED).body(SolicitudJson.of(offers.receive(idConductor, nueva)));
    }

    @GetMapping("/api/v1/conductores/{idConductor}/solicitudes")
    public List<SolicitudJson> listar(@PathVariable UUID idConductor, @RequestParam(required = false) String estado) {
        EstadoSolicitud filtro = null;
        if (estado != null) {
            try { filtro = EstadoSolicitud.valueOf(estado); }
            catch (IllegalArgumentException ex) { throw new IllegalArgumentException("estado debe ser PENDIENTE, ACEPTADO, RECHAZADO o VENCIDA."); }
        }
        return offers.list(idConductor, filtro).stream().map(SolicitudJson::of).toList();
    }

    @PostMapping("/api/v1/solicitudes/{idSolicitud}")
    public SolicitudJson responder(@PathVariable UUID idSolicitud, @RequestBody JsonNode body) {
        requireObject(body);
        return SolicitudJson.of(offers.respond(idSolicitud, text(body, "respuesta"), instant(body, "hora_rta")));
    }

    /** Ruta acordada con M5 (1.5.3). Responde 200 con lo registrado y lo omitido (conductores que ya no están DISPONIBLE). */
    @PostMapping("/api/v1/solicitudes/ofertas/lotes")
    public LoteRecibido recibirLote(@RequestBody JsonNode body) {
        requireObject(body);
        JsonNode items = body.get("ofertas");
        if (items == null || !items.isArray() || items.isEmpty()) throw new IllegalArgumentException("ofertas debe ser una lista con al menos una oferta.");
        List<LoteOfertas.Oferta> ofertas = new ArrayList<>();
        for (JsonNode item : items) {
            requireObject(item);
            ofertas.add(new LoteOfertas.Oferta(uuid(item, "oferta_id"), uuid(item, "conductor_id")));
        }
        var lote = new LoteOfertas(uuid(body, "solicitud_id"), latitud(body, "origen_latitud"), longitud(body, "origen_longitud"),
                latitud(body, "destino_latitud"), longitud(body, "destino_longitud"), text(body, "tipo_vehiculo"), ofertas, instant(body, "vence_en"));
        List<Solicitud> registradas = offers.receiveBatch(lote);
        Set<UUID> ids = new java.util.HashSet<>(registradas.stream().map(Solicitud::idSolicitudM5).toList());
        List<UUID> omitidas = ofertas.stream().map(LoteOfertas.Oferta::ofertaId).filter(id -> !ids.contains(id)).toList();
        return new LoteRecibido(registradas.size(), omitidas);
    }

    // ---- Lectura del JSON con los errores del contrato (400 SOLICITUD_INVALIDA) -------------------------

    private static void requireObject(JsonNode node) {
        if (node == null || !node.isObject()) throw new IllegalArgumentException("El cuerpo de la solicitud no es válido.");
    }

    private static String text(JsonNode body, String field) {
        JsonNode v = body.get(field);
        if (v == null || !v.isTextual() || v.asText().isBlank()) throw new IllegalArgumentException(field + " es obligatorio.");
        return v.asText();
    }

    private static UUID uuid(JsonNode body, String field) {
        try { return UUID.fromString(text(body, field)); }
        catch (IllegalArgumentException ex) { throw new IllegalArgumentException(field + " debe ser un UUID."); }
    }

    private static Instant instant(JsonNode body, String field) {
        try { return Instant.parse(text(body, field)); }
        catch (DateTimeParseException ex) { throw new IllegalArgumentException(field + " debe ser una fecha y hora ISO 8601 en UTC."); }
    }

    private static double number(JsonNode body, String field, double min, double max) {
        JsonNode v = body.get(field);
        if (v == null || !v.isNumber() || v.asDouble() < min || v.asDouble() > max)
            throw new IllegalArgumentException(field + " debe ser un número entre " + min + " y " + max + ".");
        return v.asDouble();
    }

    private static double latitud(JsonNode body, String field) { return number(body, field, -90, 90); }
    private static double longitud(JsonNode body, String field) { return number(body, field, -180, 180); }

    private static PuntoViaje punto(JsonNode body, String field) {
        JsonNode p = body.get(field);
        requireObject(p);
        String direccion = null;
        if (p.has("direccion") && !p.get("direccion").isNull()) {
            if (!p.get("direccion").isTextual() || p.get("direccion").asText().length() > 300)
                throw new IllegalArgumentException(field + ".direccion debe ser un texto de hasta 300 caracteres.");
            direccion = p.get("direccion").asText();
        }
        return new PuntoViaje(latitud(p, "latitud"), longitud(p, "longitud"), direccion);
    }

    // ---- JSON de salida con los nombres del contrato ------------------------------------------------

    public record PuntoViajeJson(double latitud, double longitud, @JsonInclude(JsonInclude.Include.ALWAYS) String direccion) {
        static PuntoViajeJson of(PuntoViaje p) { return new PuntoViajeJson(p.latitud(), p.longitud(), p.direccion()); }
    }

    /** {@code Solicitud} del contrato M3 2.0.0. {@code respuesta}, {@code hora_rta} e {@code id_viaje} salen como null explícito. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record SolicitudJson(UUID id, @JsonProperty("id_conductor") UUID idConductor, @JsonProperty("id_viaje") UUID idViaje,
            @JsonProperty("id_solicitud_m5") UUID idSolicitudM5, @JsonProperty("tipo_servicio") String tipoServicio,
            PuntoViajeJson origen, PuntoViajeJson destino, String estado, @JsonProperty("vence_en") String venceEn,
            String respuesta, @JsonProperty("hora_rta") String horaRta) {
        static SolicitudJson of(Solicitud s) {
            return new SolicitudJson(s.id(), s.driverId(), s.idViaje(), s.idSolicitudM5(), s.tipoServicio(), PuntoViajeJson.of(s.origen()),
                    PuntoViajeJson.of(s.destino()), s.estado().name(), utc(s.venceEn()), s.respuesta(), s.horaRta() == null ? null : utc(s.horaRta()));
        }
    }

    public record LoteRecibido(@JsonProperty("ofertas_registradas") int ofertasRegistradas,
            @JsonProperty("ofertas_omitidas") List<UUID> ofertasOmitidas) {}

    private static String utc(Instant instant) {
        return instant.truncatedTo(ChronoUnit.MILLIS).toString();
    }
}
