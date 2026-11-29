package ar.edu.utn.frre.m3.application.port;

import ar.edu.utn.frre.m3.application.location.DriverLocation;
import java.util.Optional;
import java.util.UUID;

/** Puerto de salida: última ubicación de cada conductor (una fila por conductor; guardar reemplaza la anterior). */
public interface DriverLocationRepository {

    Optional<DriverLocation> find(UUID driverId);

    void save(DriverLocation location);

}
