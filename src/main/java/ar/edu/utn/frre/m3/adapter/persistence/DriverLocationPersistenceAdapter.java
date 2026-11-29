package ar.edu.utn.frre.m3.adapter.persistence;

import ar.edu.utn.frre.m3.application.location.DriverLocation;
import ar.edu.utn.frre.m3.application.port.DriverLocationRepository;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Guarda la última ubicación de cada conductor en {@code driver_locations}. El "upsert" cambia según la base:
 * PostgreSQL usa {@code INSERT … ON CONFLICT} y H2 (pruebas) usa {@code MERGE … KEY}.
 */
@Repository
public class DriverLocationPersistenceAdapter implements DriverLocationRepository {

    private final JdbcTemplate jdbc;
    private volatile Boolean postgres;

    public DriverLocationPersistenceAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<DriverLocation> find(UUID driverId) {
        return jdbc.query("select driver_id, latitude, longitude, recorded_at from driver_locations where driver_id=?",
                (r, n) -> new DriverLocation(r.getObject(1, UUID.class), r.getDouble(2), r.getDouble(3), r.getTimestamp(4).toInstant()),
                driverId).stream().findFirst();
    }

    @Override
    public void save(DriverLocation l) {
        String sql = isPostgres()
                ? "insert into driver_locations(driver_id, latitude, longitude, recorded_at) values (?,?,?,?) "
                  + "on conflict (driver_id) do update set latitude=excluded.latitude, longitude=excluded.longitude, recorded_at=excluded.recorded_at"
                : "merge into driver_locations(driver_id, latitude, longitude, recorded_at) key(driver_id) values (?,?,?,?)";
        jdbc.update(sql, l.driverId(), l.latitude(), l.longitude(), Timestamp.from(l.recordedAt()));
    }

    private boolean isPostgres() {
        if (postgres == null) {
            postgres = Boolean.TRUE.equals(jdbc.execute((java.sql.Connection c) ->
                    c.getMetaData().getDatabaseProductName().toLowerCase(java.util.Locale.ROOT).contains("postgres")));
        }
        return postgres;
    }
}
