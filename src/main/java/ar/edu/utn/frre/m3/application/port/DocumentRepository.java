package ar.edu.utn.frre.m3.application.port;

import ar.edu.utn.frre.m3.domain.Document;
import ar.edu.utn.frre.m3.domain.DocumentType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentRepository {
    Document save(Document document);
    Optional<Document> findById(UUID id);
    Optional<Document> findCurrentByVehicleIdAndType(UUID vehicleId, DocumentType documentType);
    List<Document> findByVehicleIdOrderByRevisionDesc(UUID vehicleId);
    Optional<Document> findCurrentLicenseByDriverId(UUID driverId);

    /**
     * Licencia vigente de varios conductores (los que no tienen no aparecen). {@code GET /conductores} la usa para no
     * consultar conductor por conductor; el adaptador de base la resuelve con una sola consulta.
     */
    default List<Document> findCurrentLicensesByDriverIds(Collection<UUID> driverIds) {
        return driverIds.stream().map(this::findCurrentLicenseByDriverId).flatMap(Optional::stream).toList();
    }
    List<Document> findLicensesByDriverId(UUID driverId);

    /**
     * Conductores APROBADOS que tienen una licencia aprobada vencida y ninguna otra licencia aprobada vigente.
     * Los usa el control de vencimientos; sin documentos aprobados no hay nada que venza.
     */
    List<UUID> findApprovedDriversWithLapsedLicense(Instant now);

    /** Vehículos APROBADOS con seguro o cédula aprobados vencidos y sin otro aprobado vigente del mismo tipo. */
    List<UUID> findApprovedVehiclesWithLapsedDocuments(Instant now);
}
