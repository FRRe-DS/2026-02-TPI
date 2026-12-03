package ar.edu.utn.frre.m3.adapter.web;

import ar.edu.utn.frre.m3.domain.QualificationDecision;
import ar.edu.utn.frre.m3.domain.QualificationStatus;
import ar.edu.utn.frre.m3.domain.Vehicle;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class DecisionHistoryRowTest {

    private static final UUID DRIVER = UUID.randomUUID();
    private static final Instant WHEN = Instant.parse("2026-12-03T02:22:49Z");   // 23:22 del 2/12 en Argentina

    @Test void driverDecisionByTheCurrentOperatorIsReadable() {
        var row = DecisionHistoryRow.from(List.of(decision(null, "c899fd5d-ae10-4e02-b31f-61dfa4c43c49")), List.of(),
                "c899fd5d-ae10-4e02-b31f-61dfa4c43c49").getFirst();
        assertEquals("Conductor", row.target());
        assertEquals("Pendiente → Aprobado", row.change());
        assertEquals("Licencia vigente", row.reason());
        assertEquals("02/12/2026 23:22", row.when());
        assertEquals("por vos", row.actor());
    }

    @Test void vehicleDecisionShowsThePlateAndAnotherOperatorByShortId() {
        Vehicle car = new Vehicle(UUID.randomUUID(), DRIVER, "AUTO", Set.of("AUTO"), "AR", "AE456GH", "Fiat", "Cronos",
                2022, "APPROVED", 1L, WHEN);
        var row = DecisionHistoryRow.from(List.of(decision(car.getId(), "0f1e2d3c-aaaa-bbbb-cccc-000000000000")), List.of(car),
                "otro-operador").getFirst();
        assertEquals("Vehículo AE456GH · Fiat Cronos", row.target());
        assertEquals("por el operador 0f1e2d3c", row.actor());
    }

    private static QualificationDecision decision(UUID vehicleId, String actor) {
        return new QualificationDecision(UUID.randomUUID(), DRIVER, vehicleId, QualificationStatus.PENDING,
                QualificationStatus.APPROVED, "Licencia vigente", actor, 2L, WHEN);
    }
}
