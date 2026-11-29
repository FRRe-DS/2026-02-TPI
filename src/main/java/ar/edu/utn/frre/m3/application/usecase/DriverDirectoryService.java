package ar.edu.utn.frre.m3.application.usecase;

import ar.edu.utn.frre.m3.application.calificacion.DriverRatingService;
import ar.edu.utn.frre.m3.application.calificacion.RatingSummary;
import ar.edu.utn.frre.m3.application.port.DocumentRepository;
import ar.edu.utn.frre.m3.application.port.DriverRepository;
import ar.edu.utn.frre.m3.application.port.VehicleRepository;
import ar.edu.utn.frre.m3.domain.Document;
import ar.edu.utn.frre.m3.domain.Driver;
import ar.edu.utn.frre.m3.domain.QualificationStatus;
import ar.edu.utn.frre.m3.domain.Vehicle;
import ar.edu.utn.frre.m3.domain.exception.DriverNotFoundException;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Contrato M3 2.0.0 · {@code GET /conductores} y {@code GET /conductores/{id}}: arma la vista {@code ConductorConUbicacion}
 * (datos personales, licencia vigente, vehículos, estado operativo, ubicación guardada y calificaciones).
 * El listado se filtra en memoria: alcanza para la cantidad de conductores del TP.
 */
public class DriverDirectoryService {

    /** Vista de un conductor; {@code license} puede ser null. */
    public record DriverView(Driver driver, DriverOperationalStatusService.Status status, DriverOperationalStatusService.LastLocation location,
            List<Vehicle> vehicles, Document license, RatingSummary rating) {}

    private final DriverRepository drivers;
    private final VehicleRepository vehicles;
    private final DocumentRepository documents;
    private final DriverOperationalStatusService status;
    private final DriverRatingService ratings;

    public DriverDirectoryService(DriverRepository drivers, VehicleRepository vehicles, DocumentRepository documents,
            DriverOperationalStatusService status, DriverRatingService ratings) {
        this.drivers = Objects.requireNonNull(drivers);
        this.vehicles = Objects.requireNonNull(vehicles);
        this.documents = Objects.requireNonNull(documents);
        this.status = Objects.requireNonNull(status);
        this.ratings = Objects.requireNonNull(ratings);
    }

    public DriverView get(UUID driverId) {
        return view(drivers.findById(driverId).orElseThrow(() -> new DriverNotFoundException(driverId)));
    }

    public List<DriverView> list(DriverFilter filter) {
        return drivers.findAll().stream().map(this::view).filter(v -> matches(v, filter)).toList();
    }

    private DriverView view(Driver d) {
        UUID id = d.getId();
        return new DriverView(d, status.status(id), status.location(id), vehicles.findByDriverId(id),
                documents.findCurrentLicenseByDriverId(id).orElse(null), ratings.summary(id));
    }

    private static boolean matches(DriverView v, DriverFilter f) {
        if (f.estado() != null && v.status().state() != f.estado()) return false;
        if (f.habilitado() != null && (v.driver().getQualificationStatus() == QualificationStatus.APPROVED) != f.habilitado()) return false;
        if (f.tipoVehiculo() != null && v.vehicles().stream().noneMatch(car -> f.tipoVehiculo().equalsIgnoreCase(car.getVehicleType()))) return false;
        if (f.tipoServicio() != null && v.vehicles().stream().noneMatch(car -> "APPROVED".equals(car.getQualificationStatus())
                && offers(car.getServiceCategories(), f.tipoServicio()))) return false;
        return true;
    }

    /** STANDARD, PREMIUM y PETS son viajes de PASAJEROS; DELIVERY es ENVIOS. Sin categorías no ofrece ningún servicio. */
    private static boolean offers(Set<String> categories, String tipoServicio) {
        if (categories == null) return false;
        return categories.stream().anyMatch(c -> ("DELIVERY".equals(c) ? "ENVIOS" : "PASAJEROS").equals(tipoServicio));
    }
}
