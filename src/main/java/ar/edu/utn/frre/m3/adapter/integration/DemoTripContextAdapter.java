package ar.edu.utn.frre.m3.adapter.integration;

import ar.edu.utn.frre.m3.application.port.TripContextPort;
import ar.edu.utn.frre.m3.domain.TripContext;
import ar.edu.utn.frre.m3.domain.exception.DomainValidationException;
import java.util.UUID;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Contexto local para RF-3.7. No representa una integración con M6. */
@Component
@Primary
@Profile("defensa")
public class DemoTripContextAdapter implements TripContextPort {
    public static final UUID DRIVER_ID = UUID.fromString("f0000000-0000-0000-0000-000000000002");

    @Override
    public TripContext completedTrip(String tripId, UUID driverId) {
        if (!DRIVER_ID.equals(driverId))
            throw new DomainValidationException("El viaje de demostración pertenece a otro conductor.");
        String state = switch (tripId) {
            case "demo-completado-1" -> "COMPLETED";
            case "demo-pendiente-1" -> "IN_PROGRESS";
            default -> throw new DomainValidationException("Ese viaje no existe en los datos locales de demostración.");
        };
        return new TripContext(tripId, DRIVER_ID, "cliente-demo-1", state);
    }
}
