package ar.edu.utn.frre.m3.adapter.integration;

import ar.edu.utn.frre.m3.domain.exception.DomainValidationException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DemoTripContextAdapterTest {
    private final DemoTripContextAdapter adapter = new DemoTripContextAdapter();

    @Test
    void completedTripHasTheDemoDriverAndClient() {
        var trip = adapter.completedTrip("demo-completado-1", DemoTripContextAdapter.DRIVER_ID);
        assertEquals("COMPLETED", trip.status());
        assertEquals(DemoTripContextAdapter.DRIVER_ID, trip.driverId());
        assertEquals("cliente-demo-1", trip.clientId());
    }

    @Test
    void pendingTripStaysIncompleteSoTheRatingServiceRejectsIt() {
        assertEquals("IN_PROGRESS", adapter.completedTrip("demo-pendiente-1", DemoTripContextAdapter.DRIVER_ID).status());
    }

    @Test
    void unknownTripAndAnotherDriverAreRejected() {
        assertThrows(DomainValidationException.class, () -> adapter.completedTrip("inexistente", DemoTripContextAdapter.DRIVER_ID));
        assertThrows(DomainValidationException.class, () -> adapter.completedTrip("demo-completado-1", UUID.randomUUID()));
    }
}
