package ar.edu.utn.frre.m3.application.solicitud;

import java.time.Instant;
import java.util.UUID;

/**
 * Oferta de viaje que M5 le hizo a un conductor, guardada en M3 ({@code Solicitud} del contrato M3 2.0.0).
 *
 * @param idSolicitudM5 id de la oferta en M5 ({@code id_solicitud_m5}, o {@code oferta_id} del lote)
 * @param idViaje       id del viaje en M6; null si llegó por lote (M5 todavía no creó el viaje)
 * @param solicitudIdM5 id de la solicitud en M5 ({@code solicitud_id} del lote); hace falta para responderle a M5
 * @param version       contador para aplicar cambios sólo si nadie más la modificó
 */
public record Solicitud(UUID id, UUID driverId, UUID idSolicitudM5, UUID idViaje, UUID solicitudIdM5, String tipoServicio,
        PuntoViaje origen, PuntoViaje destino, EstadoSolicitud estado, Instant venceEn, String respuesta, Instant horaRta,
        Instant createdAt, long version) {

    Solicitud withAnswer(EstadoSolicitud nuevo, String respuesta, Instant horaRta) {
        return new Solicitud(id, driverId, idSolicitudM5, idViaje, solicitudIdM5, tipoServicio, origen, destino, nuevo, venceEn,
                respuesta, horaRta, createdAt, version + 1);
    }

    boolean expiredAt(Instant now) {
        return !venceEn.isAfter(now);
    }

    /** Mismos datos de negocio (para reconocer un reenvío idéntico de M5). */
    boolean sameOfferAs(Solicitud other) {
        return driverId.equals(other.driverId) && idSolicitudM5.equals(other.idSolicitudM5)
                && java.util.Objects.equals(idViaje, other.idViaje) && java.util.Objects.equals(solicitudIdM5, other.solicitudIdM5)
                && tipoServicio.equals(other.tipoServicio) && origen.equals(other.origen) && destino.equals(other.destino)
                && venceEn.equals(other.venceEn);
    }
}
