package ar.edu.utn.frre.m3.adapter.persistence.repository;

import ar.edu.utn.frre.m3.adapter.persistence.entity.DocumentJpaEntity;
import ar.edu.utn.frre.m3.domain.DocumentType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data JPA repository for DocumentJpaEntity.
 */
public interface SpringDataDocumentRepository extends JpaRepository<DocumentJpaEntity, UUID> {

    Optional<DocumentJpaEntity> findByVehicleIdAndDocumentTypeAndCurrentTrue(UUID vehicleId, DocumentType documentType);

    List<DocumentJpaEntity> findByVehicleIdOrderByRevisionDesc(UUID vehicleId);

    Optional<DocumentJpaEntity> findByDriverIdAndDocumentTypeAndVehicleIdIsNullAndCurrentTrue(UUID driverId, DocumentType type);

    /** Documento vigente del conductor (sin vehículo) de varios conductores; trae los tipos de servicio en la misma consulta. */
    @Query("select distinct d from DocumentJpaEntity d left join fetch d.serviceTypes "
            + "where d.driverId in :driverIds and d.documentType = :type and d.vehicleId is null and d.current = true")
    List<DocumentJpaEntity> findCurrentDriverDocuments(@Param("driverIds") Collection<UUID> driverIds, @Param("type") DocumentType type);

    List<DocumentJpaEntity> findByDriverIdAndDocumentTypeAndVehicleIdIsNullOrderByRevisionDesc(UUID driverId, DocumentType type);
}
