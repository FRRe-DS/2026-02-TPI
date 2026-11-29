package ar.edu.utn.frre.m3.application.calificacion;

import java.util.Optional;
import java.util.UUID;

/** Puerto de salida: calificaciones al conductor ({@code driver_ratings}, una por conductor y viaje). */
public interface DriverRatingRepository {
    Optional<CalificacionConductor> findByDriverAndViaje(UUID driverId, UUID idViaje);
    /** Devuelve {@code false} si ya había una calificación de ese conductor para ese viaje (otro pedido ganó). */
    boolean insert(CalificacionConductor calificacion);
    RatingSummary summary(UUID driverId);
}
