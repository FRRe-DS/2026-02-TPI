package ar.edu.utn.frre.m3.application.location;

import ar.edu.utn.frre.m3.application.exception.DriverNotFoundException;
import ar.edu.utn.frre.m3.application.port.AvailabilityIntentRepository;
import ar.edu.utn.frre.m3.application.port.DriverRepository;
import ar.edu.utn.frre.m3.application.port.M4LocationPort;
import ar.edu.utn.frre.m3.application.port.VehicleRepository;
import ar.edu.utn.frre.m3.domain.AvailabilityIntent;
import ar.edu.utn.frre.m3.domain.Driver;
import ar.edu.utn.frre.m3.domain.Vehicle;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Generates small, bounded movements for connected drivers and publishes them to M4.
 * The in-memory position store is intentionally isolated from the driver domain.
 */
public class LocationSimulationService {
    private static final Logger log = LoggerFactory.getLogger(LocationSimulationService.class);
    private static final ZoneId ARGENTINA = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final double MIN_LATITUDE = -27.60;
    private static final double MAX_LATITUDE = -27.32;
    private static final double MIN_LONGITUDE = -59.12;
    private static final double MAX_LONGITUDE = -58.78;
    private static final double METERS_PER_DEGREE = 111_000.0;
    private static final List<GeoPosition> RESISTENCIA_STARTS = List.of(
            new GeoPosition(-27.4511, -58.9867),
            new GeoPosition(-27.4698, -58.9506),
            new GeoPosition(-27.4302, -58.9815),
            new GeoPosition(-27.4570, -58.8306));

    private final AvailabilityIntentRepository intents;
    private final DriverRepository drivers;
    private final VehicleRepository vehicles;
    private final M4LocationPort m4;
    private final Clock clock;
    private final double maxStepMeters;
    private final ar.edu.utn.frre.m3.application.port.DriverLocationRepository locationStore;
    private final Map<UUID, LocationSnapshot> positions = new ConcurrentHashMap<>();
    private final Set<UUID> occupiedDrivers = ConcurrentHashMap.newKeySet();

    public LocationSimulationService(AvailabilityIntentRepository intents, DriverRepository drivers,
            VehicleRepository vehicles, M4LocationPort m4, Clock clock, double maxStepMeters) {
        this(intents, drivers, vehicles, m4, clock, maxStepMeters, NO_STORE);
    }

    /** Con {@code locationStore}, cada punto se guarda en la base y se relee al arrancar (contrato M3 2.0.0). */
    public LocationSimulationService(AvailabilityIntentRepository intents, DriverRepository drivers,
            VehicleRepository vehicles, M4LocationPort m4, Clock clock, double maxStepMeters,
            ar.edu.utn.frre.m3.application.port.DriverLocationRepository locationStore) {
        if (!Double.isFinite(maxStepMeters) || maxStepMeters <= 0 || maxStepMeters > 500) {
            throw new IllegalArgumentException("maxStepMeters must be between 0 and 500");
        }
        this.intents = intents;
        this.drivers = drivers;
        this.vehicles = vehicles;
        this.m4 = m4;
        this.clock = clock;
        this.maxStepMeters = maxStepMeters;
        this.locationStore = java.util.Objects.requireNonNull(locationStore);
    }

    /** Advances and sends exactly one point for each currently connected driver. */
    public void publishConnectedLocations() {
        for (AvailabilityIntent intent : intents.findConnected()) {
            if (!intent.isConnected()) continue;
            try {
                LocationSnapshot next = positions.compute(intent.getDriverId(), (driverId, current) -> {
                    GeoPosition currentPosition = current == null ? null
                            : new GeoPosition(current.latitude(), current.longitude());
                    GeoPosition position = currentPosition == null ? initialPosition(driverId) : nextPosition(currentPosition);
                    return new LocationSnapshot(driverId, position.latitude(), position.longitude(), now(), false);
                });
                store(next);
                publish(intent, next);
                markM4Synced(intent.getDriverId());
            } catch (RuntimeException ex) {
                log.warn("[LOCATION-SIM] unable to publish driver={} reason={}", intent.getDriverId(), ex.getMessage());
            }
        }
    }

    /** Repositions a driver after M6 reports a completed trip and immediately publishes it. */
    public void setCompletedTripDestination(UUID driverId, String status, GeoPosition destination) {
        if (!"FINALIZADO".equals(status)) {
            throw new IllegalArgumentException("Only FINALIZADO trips can update simulated location");
        }
        Driver driver = drivers.findById(driverId).orElseThrow(() -> DriverNotFoundException.forId(driverId));
        occupiedDrivers.remove(driverId);
        LocationSnapshot snapshot = new LocationSnapshot(driverId, destination.latitude(), destination.longitude(), now(), false);
        positions.put(driverId, snapshot);
        store(snapshot);
        AvailabilityIntent intent = intents.findByDriverId(driverId).orElse(null);
        log.info("[LOCATION-SIM] M6 completed trip reposition driver={} lat={} lng={}",
                driverId, destination.latitude(), destination.longitude());
        publish(driver, intent, snapshot);
        markM4Synced(driverId);
    }

    /** Pure movement step, clamped to the Resistencia demo area. */
    public GeoPosition nextPosition(GeoPosition current) {
        double latitudeStep = ThreadLocalRandom.current().nextDouble(-maxStepMeters, maxStepMeters)
                / METERS_PER_DEGREE;
        double longitudeScale = Math.cos(Math.toRadians(current.latitude())) * METERS_PER_DEGREE;
        double longitudeStep = ThreadLocalRandom.current().nextDouble(-maxStepMeters, maxStepMeters)
                / longitudeScale;
        double latitude = current.latitude() + latitudeStep;
        double longitude = current.longitude() + longitudeStep;
        if (insideResistencia(current)) {
            latitude = reflect(latitude, MIN_LATITUDE, MAX_LATITUDE);
            longitude = reflect(longitude, MIN_LONGITUDE, MAX_LONGITUDE);
        }
        return new GeoPosition(latitude, longitude);
    }

    public GeoPosition currentPosition(UUID driverId) {
        LocationSnapshot snapshot = currentLocation(driverId);
        return snapshot == null ? null : new GeoPosition(snapshot.latitude(), snapshot.longitude());
    }

    /** Última ubicación: la del simulador en memoria o, si M3 se reinició, la guardada en la base. */
    public LocationSnapshot currentLocation(UUID driverId) {
        LocationSnapshot cached = positions.get(driverId);
        if (cached != null) return cached;
        return locationStore.find(driverId).map(this::remember).orElse(null);
    }

    /**
     * Igual que {@link #currentLocation} para varios conductores ({@code GET /conductores}): lo que no está en memoria se
     * lee de la base en una sola consulta. Los conductores sin ubicación no aparecen en el resultado.
     */
    public Map<UUID, LocationSnapshot> currentLocations(Collection<UUID> driverIds) {
        Map<UUID, LocationSnapshot> found = new HashMap<>();
        List<UUID> missing = new ArrayList<>();
        for (UUID driverId : driverIds) {
            LocationSnapshot cached = positions.get(driverId);
            if (cached != null) found.put(driverId, cached);
            else missing.add(driverId);
        }
        if (!missing.isEmpty()) {
            locationStore.findByDriverIds(missing).forEach(stored -> found.put(stored.driverId(), remember(stored)));
        }
        return found;
    }

    /** Guarda en memoria la ubicación leída de la base (si mientras tanto llegó una más nueva, gana esa). */
    private LocationSnapshot remember(DriverLocation stored) {
        return positions.computeIfAbsent(stored.driverId(), id -> new LocationSnapshot(id,
                stored.latitude(), stored.longitude(), OffsetDateTime.ofInstant(stored.recordedAt(), ARGENTINA), false));
    }

    /**
     * Ubicación informada por el conductor ({@code PATCH /conductores/{id}/estado} con latitud y longitud).
     * Se guarda con la hora del servidor y se le manda a M4; si M4 falla, la ubicación queda guardada igual.
     */
    public LocationSnapshot recordReportedLocation(UUID driverId, double latitude, double longitude) {
        Driver driver = drivers.findById(driverId).orElseThrow(() -> DriverNotFoundException.forId(driverId));
        LocationSnapshot snapshot = new LocationSnapshot(driverId, latitude, longitude, now(), false);
        positions.put(driverId, snapshot);
        store(snapshot);
        try {
            publish(driver, intents.findByDriverId(driverId).orElse(null), snapshot);
            markM4Synced(driverId);
        } catch (RuntimeException ex) {
            log.warn("[LOCATION] driver={} ubicación guardada, pero no se pudo enviar a M4", driverId);
        }
        return positions.get(driverId);
    }

    private void store(LocationSnapshot snapshot) {
        locationStore.save(new DriverLocation(snapshot.driverId(), snapshot.latitude(), snapshot.longitude(),
                snapshot.recordedAt().toInstant()));
    }

    /** True mientras el conductor tiene un viaje asignado o en curso (estado en memoria, se pierde al reiniciar). */
    public boolean isOccupied(UUID driverId) {
        return occupiedDrivers.contains(driverId);
    }

    /** Publishes busy state with location without changing the driver's persisted availability intent. */
    public void setOccupied(UUID driverId, boolean occupied) {
        if (occupied) occupiedDrivers.add(driverId);
        else occupiedDrivers.remove(driverId);
        if (!occupied) return;
        AvailabilityIntent intent = intents.findByDriverId(driverId).orElse(null);
        if (intent == null || !intent.isConnected()) return;
        try {
            LocationSnapshot snapshot = positions.computeIfAbsent(driverId, id -> {
                GeoPosition initial = initialPosition(id);
                return new LocationSnapshot(id, initial.latitude(), initial.longitude(), now(), false);
            });
            store(snapshot);
            publish(intent, snapshot);
            markM4Synced(driverId);
        } catch (RuntimeException ex) {
            log.warn("[LOCATION-SIM] unable to publish occupied state driver={} reason={}", driverId, ex.getMessage());
        }
    }

    private GeoPosition initialPosition(UUID driverId) {
        return RESISTENCIA_STARTS.get(Math.floorMod(driverId.hashCode(), RESISTENCIA_STARTS.size()));
    }

    private double reflect(double value, double minimum, double maximum) {
        if (value < minimum) return minimum + (minimum - value);
        if (value > maximum) return maximum - (value - maximum);
        return value;
    }

    private boolean insideResistencia(GeoPosition position) {
        return position.latitude() >= MIN_LATITUDE && position.latitude() <= MAX_LATITUDE
                && position.longitude() >= MIN_LONGITUDE && position.longitude() <= MAX_LONGITUDE;
    }

    private void publish(AvailabilityIntent intent, LocationSnapshot snapshot) {
        Driver driver = drivers.findById(intent.getDriverId())
                .orElseThrow(() -> DriverNotFoundException.forId(intent.getDriverId()));
        publish(driver, intent, snapshot);
    }

    private void publish(Driver driver, AvailabilityIntent intent, LocationSnapshot snapshot) {
        Vehicle vehicle = intent == null || intent.getVehicleId() == null ? null : vehicles.findById(intent.getVehicleId()).orElse(null);
        boolean enabled = driver.getQualificationStatus() != null
                && driver.getQualificationStatus().isApproved()
                && vehicle != null && "APPROVED".equals(vehicle.getQualificationStatus());
        boolean connected = intent != null && intent.isConnected();
        boolean available = connected && intent.effectiveAvailable() && enabled && !occupiedDrivers.contains(driver.getId());
        LocationUpdate update = new LocationUpdate(driver.getId(), vehicle == null ? null : vehicle.getId(), enabled,
                vehicle == null ? null : vehicle.getVehicleType(), connected, available,
                snapshot.latitude(), snapshot.longitude(), snapshot.recordedAt());
        log.info("[LOCATION-SIM] driver={} lat={} lng={}", driver.getId(), snapshot.latitude(), snapshot.longitude());
        log.info("[LOCATION-SIM] sending location to M4 driver={}", driver.getId());
        m4.sendLocation(update);
        log.info("[LOCATION-SIM] M4 sync successful driver={}", driver.getId());
    }

    private void markM4Synced(UUID driverId) {
        positions.computeIfPresent(driverId, (id, current) -> new LocationSnapshot(id,
                current.latitude(), current.longitude(), current.recordedAt(), true));
    }

    private OffsetDateTime now() {
        return OffsetDateTime.ofInstant(clock.instant(), ARGENTINA);
    }

    /** Sin base (pruebas y configuraciones viejas): la ubicación vive sólo en memoria, como antes. */
    private static final ar.edu.utn.frre.m3.application.port.DriverLocationRepository NO_STORE =
            new ar.edu.utn.frre.m3.application.port.DriverLocationRepository() {
                public java.util.Optional<DriverLocation> find(UUID driverId) { return java.util.Optional.empty(); }
                public void save(DriverLocation location) { }
            };

    public record LocationSnapshot(UUID driverId, double latitude, double longitude,
            OffsetDateTime recordedAt, boolean m4Synced) {}
}
