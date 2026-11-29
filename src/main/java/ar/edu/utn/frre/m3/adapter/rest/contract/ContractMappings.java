package ar.edu.utn.frre.m3.adapter.rest.contract;

import ar.edu.utn.frre.m3.domain.Document;
import ar.edu.utn.frre.m3.domain.DriverOperationalState;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Traducción del vocabulario interno de M3 al del contrato M3 2.0.0 (valores en español y fechas). */
public final class ContractMappings {

    private ContractMappings() {}

    public static final ZoneId ARGENTINA = ZoneId.of("America/Argentina/Buenos_Aires");

    public static final Map<String, String> QUALIFICATION = Map.of(
            "PENDING", "PENDIENTE", "APPROVED", "APROBADA", "OBSERVED", "OBSERVADA",
            "SUSPENDED", "SUSPENDIDA", "REJECTED", "RECHAZADA");

    public static final Map<DriverOperationalState, String> STATE = Map.of(
            DriverOperationalState.OFFLINE, "DESCONECTADO", DriverOperationalState.CONNECTED, "CONECTADO",
            DriverOperationalState.AVAILABLE, "DISPONIBLE", DriverOperationalState.BUSY, "OCUPADO");

    public static String habilitacion(String qualificationStatus) {
        return qualificationStatus == null ? null : QUALIFICATION.getOrDefault(qualificationStatus, qualificationStatus);
    }

    /** Categorías de servicio del vehículo → tipos del contrato: STANDARD, PREMIUM y PETS son PASAJEROS; DELIVERY es ENVIOS. */
    public static List<String> serviceTypes(Set<String> categories) {
        if (categories == null) return List.of();
        var types = new LinkedHashSet<String>();
        for (String category : categories) types.add("DELIVERY".equals(category) ? "ENVIOS" : "PASAJEROS");
        return List.copyOf(types);
    }

    public static String utc(Instant instant) {
        return instant == null ? null : instant.truncatedTo(ChronoUnit.MILLIS).toString();
    }

    public static LocalDate fecha(Instant instant) {
        return instant == null ? null : LocalDate.ofInstant(instant, ARGENTINA);
    }

    /** {@code url_archivo}: sólo si la referencia guardada es http(s); si no, null (limitación de la carga de documentos). */
    public static String urlArchivo(Document d) {
        String ref = d.getStorageReference();
        return ref != null && ref.matches("(?i)^https?://.*") ? ref : null;
    }

    public static String estadoDocumento(Document d, Instant now) {
        return d.isExpired(now) ? "VENCIDO" : "VIGENTE";
    }
}
