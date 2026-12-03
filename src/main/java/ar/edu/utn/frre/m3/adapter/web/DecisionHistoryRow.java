package ar.edu.utn.frre.m3.adapter.web;

import ar.edu.utn.frre.m3.domain.QualificationDecision;
import ar.edu.utn.frre.m3.domain.Vehicle;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * One line of the operator's "Historial de decisiones", ready to read: what was decided (driver or the vehicle's
 * plate), the change in Spanish, the reason, a local date and who decided. Presentation only; the stored decision
 * keeps the operator's identity subject and the UTC instant.
 */
public record DecisionHistoryRow(String target, String change, String reason, String when, String actor) {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("America/Argentina/Buenos_Aires"));
    private static final StatusLabels LABELS = new StatusLabels();

    /** @param currentActor identity subject of the operator looking at the page (shown as "vos"). */
    public static List<DecisionHistoryRow> from(List<QualificationDecision> decisions, List<Vehicle> vehicles,
            String currentActor) {
        Map<UUID, Vehicle> byId = vehicles.stream().collect(Collectors.toMap(Vehicle::getId, Function.identity(), (a, b) -> a));
        return decisions.stream().map(d -> new DecisionHistoryRow(
                target(d.vehicleId(), byId),
                LABELS.of(d.previousStatus()) + " → " + LABELS.of(d.newStatus()),
                d.reason(),
                d.occurredAt() == null ? "" : WHEN.format(d.occurredAt()),
                actor(d.actorSubject(), currentActor))).toList();
    }

    private static String target(UUID vehicleId, Map<UUID, Vehicle> vehicles) {
        if (vehicleId == null) return "Conductor";
        Vehicle v = vehicles.get(vehicleId);
        return v == null ? "Vehículo" : "Vehículo " + v.getPlate() + " · " + v.getMake() + " " + v.getModel();
    }

    /** M3 only stores the operator's subject (M1 owns names), so other operators are shown by a short id. */
    private static String actor(String subject, String currentActor) {
        if (subject == null || subject.isBlank()) return "operador";
        if (subject.equals(currentActor)) return "por vos";
        return "por el operador " + (subject.length() > 8 ? subject.substring(0, 8) : subject);
    }
}
