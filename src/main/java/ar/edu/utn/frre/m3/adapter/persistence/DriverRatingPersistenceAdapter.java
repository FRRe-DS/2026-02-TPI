package ar.edu.utn.frre.m3.adapter.persistence;

import ar.edu.utn.frre.m3.application.calificacion.CalificacionConductor;
import ar.edu.utn.frre.m3.application.calificacion.DriverRatingRepository;
import ar.edu.utn.frre.m3.application.calificacion.RatingSummary;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Calificaciones al conductor en {@code driver_ratings}. El UNIQUE (driver_id, id_viaje) evita calificar dos veces el mismo viaje. */
@Repository
public class DriverRatingPersistenceAdapter implements DriverRatingRepository {

    private final JdbcTemplate jdbc;

    public DriverRatingPersistenceAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<CalificacionConductor> findByDriverAndViaje(UUID driverId, UUID idViaje) {
        return jdbc.query("select id, id_viaje, driver_id, puntaje, fecha from driver_ratings where driver_id=? and id_viaje=?",
                (r, n) -> new CalificacionConductor(r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getObject(3, UUID.class),
                        r.getInt(4), r.getTimestamp(5).toInstant()), driverId, idViaje).stream().findFirst();
    }

    @Override
    public boolean insert(CalificacionConductor c) {
        try {
            jdbc.update("insert into driver_ratings(id, driver_id, id_viaje, puntaje, fecha) values (?,?,?,?,?)",
                    c.id(), c.idConductor(), c.idViaje(), c.puntaje(), Timestamp.from(c.fecha()));
            return true;
        } catch (DuplicateKeyException alreadyRated) {
            return false;
        }
    }

    @Override
    public RatingSummary summary(UUID driverId) {
        return jdbc.queryForObject("select avg(puntaje * 1.0), count(*) from driver_ratings where driver_id=?",
                (r, n) -> {
                    int count = r.getInt(2);
                    return new RatingSummary(count == 0 ? null : r.getDouble(1), count);
                }, driverId);
    }
}
