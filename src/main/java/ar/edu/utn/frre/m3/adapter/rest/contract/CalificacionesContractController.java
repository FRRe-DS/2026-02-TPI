package ar.edu.utn.frre.m3.adapter.rest.contract;

import ar.edu.utn.frre.m3.application.calificacion.CalificacionConductor;
import ar.edu.utn.frre.m3.application.calificacion.DriverRatingService;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Contrato M3 2.0.0 · {@code POST /api/v1/conductores/{id_conductor}/calificaciones}: M6 (rol servicio) registra el puntaje que
 * el pasajero le dio al conductor. Responde 201 con {@code CalificacionConductor}, también ante un reenvío idéntico.
 */
@RestController
public class CalificacionesContractController {

    private final DriverRatingService ratings;

    public CalificacionesContractController(DriverRatingService ratings) {
        this.ratings = ratings;
    }

    @PostMapping("/api/v1/conductores/{idConductor}/calificaciones")
    public ResponseEntity<CalificacionJson> calificar(@PathVariable UUID idConductor, @RequestBody JsonNode body) {
        if (body == null || !body.isObject()) throw new IllegalArgumentException("El cuerpo de la solicitud no es válido.");
        JsonNode viaje = body.get("id_viaje"), puntaje = body.get("puntaje");
        if (viaje == null || !viaje.isTextual()) throw new IllegalArgumentException("id_viaje es obligatorio.");
        UUID idViaje;
        try { idViaje = UUID.fromString(viaje.asText()); }
        catch (IllegalArgumentException ex) { throw new IllegalArgumentException("id_viaje debe ser un UUID."); }
        if (puntaje == null || !puntaje.isIntegralNumber()) throw new IllegalArgumentException("puntaje debe ser un número entero.");
        return ResponseEntity.status(HttpStatus.CREATED).body(CalificacionJson.of(ratings.rate(idConductor, idViaje, puntaje.asInt())));
    }

    public record CalificacionJson(UUID id, @JsonProperty("id_viaje") UUID idViaje, @JsonProperty("id_conductor") UUID idConductor,
            int puntaje, String fecha) {
        static CalificacionJson of(CalificacionConductor c) {
            return new CalificacionJson(c.id(), c.idViaje(), c.idConductor(), c.puntaje(), c.fecha().truncatedTo(ChronoUnit.MILLIS).toString());
        }
    }
}
