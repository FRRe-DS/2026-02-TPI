package ar.edu.utn.frre.m3.adapter.rest.contract;

import ar.edu.utn.frre.m3.adapter.persistence.entity.DriverJpaEntity;
import ar.edu.utn.frre.m3.adapter.persistence.repository.SpringDataDriverRepository;
import ar.edu.utn.frre.m3.application.solicitud.EstadoSolicitud;
import ar.edu.utn.frre.m3.application.solicitud.PuntoViaje;
import ar.edu.utn.frre.m3.application.solicitud.Solicitud;
import ar.edu.utn.frre.m3.application.solicitud.SolicitudRepository;
import ar.edu.utn.frre.m3.application.viaje.TripLink;
import ar.edu.utn.frre.m3.application.viaje.TripLinkRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import static org.hamcrest.Matchers.endsWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Contrato M3 2.0.0 · {@code POST /conductores/{id_conductor}/calificaciones} (la invoca M6 con rol servicio). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CalificacionesContractTest {

    @Autowired MockMvc mvc;
    @Autowired SpringDataDriverRepository drivers;
    @Autowired SolicitudRepository offers;
    @Autowired TripLinkRepository links;

    UUID ana, viaje, solicitudM5;

    @BeforeEach
    void anaAcceptedATrip() {
        ana = UUID.randomUUID(); viaje = UUID.randomUUID(); solicitudM5 = UUID.randomUUID();
        Instant now = Instant.now();
        drivers.saveAndFlush(new DriverJpaEntity(ana, "ana-" + ana, "Ana", "APPROVED", 1L, now, now));
        var punto = new PuntoViaje(-27.45, -58.98, null);
        offers.insert(new Solicitud(UUID.randomUUID(), ana, UUID.randomUUID(), viaje, solicitudM5, "PASAJEROS", punto, punto,
                EstadoSolicitud.ACEPTADO, now.plusSeconds(30), "ACEPTADO", now, now, 1));
    }

    ResultActions rate(UUID idViaje, Object puntaje) throws Exception {
        return mvc.perform(post("/api/v1/conductores/" + ana + "/calificaciones").contentType("application/json")
                .content("{\"id_viaje\":\"" + idViaje + "\",\"puntaje\":" + puntaje + "}"));
    }

    @Test @DisplayName("M6 califica un viaje aceptado: 201 con los nombres del contrato")
    void m6RatesAnAcceptedTrip() throws Exception {
        rate(viaje, 5).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.id_viaje").value(viaje.toString()))
                .andExpect(jsonPath("$.id_conductor").value(ana.toString()))
                .andExpect(jsonPath("$.puntaje").value(5))
                .andExpect(jsonPath("$.fecha").value(endsWith("Z")));
    }

    @Test @DisplayName("Reenvío idéntico: 201 con la misma calificación; otro puntaje: 409 CALIFICACION_DUPLICADA")
    void resendAndDuplicate() throws Exception {
        String first = rate(viaje, 4).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = new com.fasterxml.jackson.databind.ObjectMapper().readTree(first).get("id").asText();
        rate(viaje, 4).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        rate(viaje, 1).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("CALIFICACION_DUPLICADA"));
    }

    @Test @DisplayName("Puntaje fuera de 1..5: 422 DATOS_INVALIDOS; no numérico o faltante: 400")
    void invalidScores() throws Exception {
        rate(viaje, 0).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"));
        rate(viaje, 6).andExpect(status().isUnprocessableEntity());
        rate(viaje, "\"cinco\"").andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
        mvc.perform(post("/api/v1/conductores/" + ana + "/calificaciones").contentType("application/json").content("{\"puntaje\":5}"))
                .andExpect(status().isBadRequest());
    }

    @Test @DisplayName("Viaje sin oferta aceptada de Ana: 404 NO_ENCONTRADO")
    void tripWithoutAcceptedOfferIs404() throws Exception {
        rate(UUID.randomUUID(), 5).andExpect(status().isNotFound()).andExpect(jsonPath("$.codigo").value("NO_ENCONTRADO"));
    }

    @Test @DisplayName("Oferta que llegó por lote (sin id_viaje): se acepta si M6 manda el requestId (= solicitud_id de M5)")
    void batchOfferIsMatchedBySolicitudId() throws Exception {
        rate(solicitudM5, 5).andExpect(status().isCreated()).andExpect(jsonPath("$.id_viaje").value(solicitudM5.toString()));
    }

    /** Otra oferta ACEPTADO de Ana que llegó por lote: sin id_viaje, con el solicitud_id de M5 dado. */
    Solicitud batchOfferOfAna(UUID solicitudId) {
        Instant now = Instant.now();
        var punto = new PuntoViaje(-27.45, -58.98, null);
        var offer = new Solicitud(UUID.randomUUID(), ana, UUID.randomUUID(), null, solicitudId, "PASAJEROS", punto, punto,
                EstadoSolicitud.ACEPTADO, now.plusSeconds(30), "ACEPTADO", now, now, 1);
        offers.insert(offer);
        return offer;
    }

    @Test @DisplayName("T8 · Oferta por lote sin id_viaje: M6 la califica con su tripId gracias al vínculo de TripCreated")
    void batchOfferIsMatchedByTripLink() throws Exception {
        UUID solicitud = UUID.randomUUID(), tripM6 = UUID.randomUUID();
        batchOfferOfAna(solicitud);
        links.link(new TripLink(solicitud, tripM6, ana, Instant.now()));
        rate(tripM6, 4).andExpect(status().isCreated()).andExpect(jsonPath("$.id_viaje").value(tripM6.toString()));
    }

    @Test @DisplayName("T8 · Un vínculo de otro conductor no sirve para calificar a Ana: 404")
    void tripLinkOfAnotherDriverDoesNotMatch() throws Exception {
        UUID solicitud = UUID.randomUUID(), tripM6 = UUID.randomUUID();
        batchOfferOfAna(solicitud);
        links.link(new TripLink(solicitud, tripM6, UUID.randomUUID(), Instant.now()));
        rate(tripM6, 4).andExpect(status().isNotFound());
    }

    @Test @DisplayName("T8 · El id_viaje que completa TripCreated queda guardado en la oferta")
    void withIdViajeIsSaved() {
        UUID tripM6 = UUID.randomUUID();
        Solicitud offer = batchOfferOfAna(UUID.randomUUID());
        assertTrue(offers.updateIfVersion(offer.withIdViaje(tripM6), offer.version()));
        assertEquals(tripM6, offers.findById(offer.id()).orElseThrow().idViaje());
    }
}
