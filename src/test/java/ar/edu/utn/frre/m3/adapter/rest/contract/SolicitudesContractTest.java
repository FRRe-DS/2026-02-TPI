package ar.edu.utn.frre.m3.adapter.rest.contract;

import ar.edu.utn.frre.m3.adapter.integration.ServiceTokenProvider;
import ar.edu.utn.frre.m3.adapter.persistence.entity.DriverJpaEntity;
import ar.edu.utn.frre.m3.adapter.persistence.entity.VehicleJpaEntity;
import ar.edu.utn.frre.m3.adapter.persistence.repository.SpringDataDriverRepository;
import ar.edu.utn.frre.m3.adapter.persistence.repository.SpringDataVehicleRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import jakarta.persistence.EntityManager;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * T8 · Solicitudes con los nombres del contrato M3 2.0.0, más la ruta de lotes acordada con M5 1.5.3 (29/11).
 * M5 está simulado con un servidor HTTP local que imita {@code POST /api/v1/ofertas/{oferta_id}/responder}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SolicitudesContractTest {

    static final FakeM5 M5 = FakeM5.start();

    @DynamicPropertySource
    static void m5(DynamicPropertyRegistry r) {
        r.add("m3.integration.m5-base-url", M5::baseUrl);
        // El mismo límite que en producción (contrato M3 2.0.0: M5 confirma en hasta 2 s). Con 300 ms la prueba de 409
        // fallaba en el CI de GitHub, que es más lento que una compu local.
        r.add("m3.integration.m5-response-timeout-ms", () -> "2000");
    }

    @AfterAll static void stop() { M5.server.stop(0); }

    @Autowired MockMvc mvc;
    @Autowired SpringDataDriverRepository drivers;
    @Autowired SpringDataVehicleRepository vehicles;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entities;
    @Autowired ar.edu.utn.frre.m3.application.port.DocumentRepository documents;
    @MockBean ServiceTokenProvider tokens;

    UUID ana, car;
    String subject;

    @BeforeEach
    void anaIsAvailable() throws Exception {
        M5.reset();
        when(tokens.token(anyString())).thenReturn("token-m3");
        ana = UUID.randomUUID(); car = UUID.randomUUID(); subject = "ana-" + ana;
        available(ana, car, subject);
    }

    void available(UUID driver, UUID vehicle, String sub) throws Exception {
        Instant now = Instant.now();
        drivers.saveAndFlush(new DriverJpaEntity(driver, sub, "Conductor", "APPROVED", 1L, now, now));
        vehicles.saveAndFlush(new VehicleJpaEntity(vehicle, driver, "AUTO", "AUTO", "AR", "AA" + driver.toString().substring(0, 3) + "BB",
                "Fiat", "Cronos", 2023, "APPROVED", 1L, now, now));
        ar.edu.utn.frre.m3.support.ApprovedDocuments.save(documents, driver, vehicle);
        mvc.perform(patch("/api/v1/conductores/" + driver + "/estado").with(user(sub)).contentType("application/json")
                .content("{\"estado\":\"DISPONIBLE\",\"id_vehiculo_activo\":\"" + vehicle + "\"}")).andExpect(status().isOk());
        entities.flush();
    }

    static String vence(long seconds) { return Instant.now().plusSeconds(seconds).truncatedTo(ChronoUnit.MILLIS).toString(); }

    static String oferta(UUID idM5, UUID viaje, String vence) {
        return """
            {"id_solicitud_m5":"%s","id_viaje":"%s","tipo_servicio":"PASAJEROS",
             "origen":{"latitud":-27.4511,"longitud":-58.9867,"direccion":"Av. 9 de Julio 500"},
             "destino":{"latitud":-27.4698,"longitud":-58.8306,"direccion":"Av. Sarmiento 1200"},"vence_en":"%s"}"""
                .formatted(idM5, viaje, vence);
    }

    static String lote(UUID solicitudM5, String vence, UUID... ofertaYConductor) {
        StringBuilder ofertas = new StringBuilder();
        for (int i = 0; i < ofertaYConductor.length; i += 2) {
            if (i > 0) ofertas.append(',');
            ofertas.append("{\"oferta_id\":\"").append(ofertaYConductor[i]).append("\",\"conductor_id\":\"").append(ofertaYConductor[i + 1]).append("\"}");
        }
        return """
            {"solicitud_id":"%s","origen_latitud":-27.4511,"origen_longitud":-58.9867,"destino_latitud":-27.4698,
             "destino_longitud":-58.8306,"tipo_vehiculo":"AUTO","ofertas":[%s],"vence_en":"%s"}""".formatted(solicitudM5, ofertas, vence);
    }

    ResultActions deliver(String json) throws Exception {
        ResultActions r = mvc.perform(post("/api/v1/conductores/" + ana + "/solicitudes").contentType("application/json").content(json));
        entities.flush(); return r;
    }

    ResultActions deliverBatch(String json) throws Exception {
        ResultActions r = mvc.perform(post("/api/v1/solicitudes/ofertas/lotes").contentType("application/json").content(json));
        entities.flush(); return r;
    }

    ResultActions answer(UUID solicitud, String respuesta) throws Exception {
        ResultActions r = mvc.perform(post("/api/v1/solicitudes/" + solicitud).with(user(subject)).contentType("application/json")
                .content("{\"respuesta\":\"" + respuesta + "\",\"hora_rta\":\"" + vence(0) + "\"}"));
        entities.flush(); return r;
    }

    UUID idOf(ResultActions r) throws Exception {
        return UUID.fromString(new ObjectMapper().readTree(r.andReturn().getResponse().getContentAsString()).get("id").asText());
    }

    UUID onlyOfferOfAna() throws Exception {
        String json = mvc.perform(get("/api/v1/conductores/" + ana + "/solicitudes").with(user(subject))).andReturn().getResponse().getContentAsString();
        JsonNode list = new ObjectMapper().readTree(json);
        assertEquals(1, list.size());
        return UUID.fromString(list.get(0).get("id").asText());
    }

    String estadoDeAna() throws Exception {
        String json = mvc.perform(get("/api/v1/conductores/" + ana + "/estado").with(user(subject))).andReturn().getResponse().getContentAsString();
        return new ObjectMapper().readTree(json).get("estado").asText();
    }

    // ---- Recepción individual (contrato M3 2.0.0) ---------------------------------------------------

    @Test @DisplayName("M5 entrega una oferta: 201 PENDIENTE con los nombres del contrato")
    void m5DeliversAnOfferAndItIsStoredPending() throws Exception {
        UUID idM5 = UUID.randomUUID(), viaje = UUID.randomUUID();
        deliver(oferta(idM5, viaje, vence(30)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.id_conductor").value(ana.toString()))
                .andExpect(jsonPath("$.id_viaje").value(viaje.toString()))
                .andExpect(jsonPath("$.id_solicitud_m5").value(idM5.toString()))
                .andExpect(jsonPath("$.tipo_servicio").value("PASAJEROS"))
                .andExpect(jsonPath("$.origen.latitud").value(-27.4511))
                .andExpect(jsonPath("$.destino.direccion").value("Av. Sarmiento 1200"))
                .andExpect(jsonPath("$.estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.respuesta").value(nullValue()))
                .andExpect(jsonPath("$.hora_rta").value(nullValue()));
    }

    @Test @DisplayName("Reenvío idéntico: 201 con la misma oferta; con otros datos: 409 SOLICITUD_DUPLICADA")
    void resendsAndDuplicates() throws Exception {
        UUID idM5 = UUID.randomUUID(), viaje = UUID.randomUUID(); String v = vence(30);
        UUID first = idOf(deliver(oferta(idM5, viaje, v)).andExpect(status().isCreated()));
        assertEquals(first, idOf(deliver(oferta(idM5, viaje, v)).andExpect(status().isCreated())));
        deliver(oferta(idM5, viaje, vence(90))).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("SOLICITUD_DUPLICADA"));
        deliver(oferta(UUID.randomUUID(), viaje, v)).andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("SOLICITUD_DUPLICADA"));
    }

    @Test @DisplayName("Ana en pausa: 422 CONDUCTOR_NO_HABILITADO; oferta vencida: 422 DATOS_INVALIDOS")
    void notAvailableOrExpiredIs422() throws Exception {
        deliver(oferta(UUID.randomUUID(), UUID.randomUUID(), vence(-1))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"));
        mvc.perform(patch("/api/v1/conductores/" + ana + "/estado").with(user(subject)).contentType("application/json").content("{\"estado\":\"CONECTADO\"}"));
        entities.flush();
        deliver(oferta(UUID.randomUUID(), UUID.randomUUID(), vence(30))).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.codigo").value("CONDUCTOR_NO_HABILITADO"));
    }

    @Test @DisplayName("Cuerpo inválido (tipo de servicio fuera del enum, latitud fuera de rango): 400")
    void malformedOfferIsBadRequest() throws Exception {
        deliver(oferta(UUID.randomUUID(), UUID.randomUUID(), vence(30)).replace("PASAJEROS", "CARGA")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
        deliver(oferta(UUID.randomUUID(), UUID.randomUUID(), vence(30)).replace("-27.4511", "-95")).andExpect(status().isBadRequest());
    }

    @Test @DisplayName("Conductor inexistente: 404")
    void unknownDriverIs404() throws Exception {
        mvc.perform(post("/api/v1/conductores/" + UUID.randomUUID() + "/solicitudes").contentType("application/json")
                .content(oferta(UUID.randomUUID(), UUID.randomUUID(), vence(30)))).andExpect(status().isNotFound());
    }

    // ---- Recepción por lote (acuerdo con M5) --------------------------------------------------------

    @Test @DisplayName("M5 entrega un lote: 200 y cada oferta queda como solicitud de su conductor")
    void m5DeliversABatchAndEachOfferIsStored() throws Exception {
        UUID beto = UUID.randomUUID(); available(beto, UUID.randomUUID(), "beto-" + beto);
        UUID solicitudM5 = UUID.randomUUID(), o1 = UUID.randomUUID(), o2 = UUID.randomUUID();
        deliverBatch(lote(solicitudM5, vence(30), o1, ana, o2, beto)).andExpect(status().isOk())
                .andExpect(jsonPath("$.ofertas_registradas").value(2));
        mvc.perform(get("/api/v1/conductores/" + ana + "/solicitudes").with(user(subject)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id_solicitud_m5").value(o1.toString()))
                .andExpect(jsonPath("$[0].id_viaje").value(nullValue()))
                .andExpect(jsonPath("$[0].tipo_servicio").value("PASAJEROS"))
                .andExpect(jsonPath("$[0].estado").value("PENDIENTE"));
    }

    @Test @DisplayName("Lote reenviado idéntico: 200 sin duplicar")
    void identicalBatchResendCreatesNothing() throws Exception {
        UUID solicitudM5 = UUID.randomUUID(), o1 = UUID.randomUUID(); String v = vence(30);
        deliverBatch(lote(solicitudM5, v, o1, ana)).andExpect(status().isOk());
        deliverBatch(lote(solicitudM5, v, o1, ana)).andExpect(status().isOk());
        assertEquals(1, jdbc.queryForObject("select count(*) from driver_offers where driver_id=?", Integer.class, ana));
    }

    @Test @DisplayName("Lote con un conductor no disponible: 200 y se omite sólo esa oferta (confirmado por M5)")
    void batchWithUnavailableDriverSkipsOnlyThatOffer() throws Exception {
        UUID desconocido = UUID.randomUUID(), o1 = UUID.randomUUID(), o2 = UUID.randomUUID();
        deliverBatch(lote(UUID.randomUUID(), vence(30), o1, ana, o2, desconocido)).andExpect(status().isOk())
                .andExpect(jsonPath("$.ofertas_registradas").value(1))
                .andExpect(jsonPath("$.ofertas_omitidas[0]").value(o2.toString()));
    }

    @Test @DisplayName("Lote sin ofertas o con campos faltantes: 400")
    void malformedBatchIsBadRequest() throws Exception {
        deliverBatch(lote(UUID.randomUUID(), vence(30))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
        deliverBatch("{\"solicitud_id\":\"" + UUID.randomUUID() + "\"}").andExpect(status().isBadRequest());
    }

    // ---- Respuesta del conductor --------------------------------------------------------------------

    @Test @DisplayName("Rechazar: 200 RECHAZADO y M5 no recibe nada")
    void rejectingDoesNotCallM5() throws Exception {
        UUID s = idOf(deliver(oferta(UUID.randomUUID(), UUID.randomUUID(), vence(30))));
        answer(s, "RECHAZADO").andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("RECHAZADO"))
                .andExpect(jsonPath("$.respuesta").value("RECHAZADO")).andExpect(jsonPath("$.hora_rta").isString());
        assertTrue(M5.requests.isEmpty());
    }

    @Test @DisplayName("Aceptar una oferta del lote: M5 recibe oferta_id y solicitud_id, y Ana queda OCUPADO")
    void batchOfferAcceptedForwardsSolicitudIdToM5() throws Exception {
        UUID solicitudM5 = UUID.randomUUID(), o1 = UUID.randomUUID();
        deliverBatch(lote(solicitudM5, vence(30), o1, ana)).andExpect(status().isOk());
        answer(onlyOfferOfAna(), "ACEPTADO").andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("ACEPTADO"));

        assertEquals("/api/v1/ofertas/" + o1 + "/responder", M5.requests.getFirst().path());
        JsonNode sent = new ObjectMapper().readTree(M5.requests.getFirst().body());
        assertEquals(solicitudM5.toString(), sent.get("solicitud_id").asText());
        assertEquals(o1.toString(), sent.get("oferta_id").asText());
        assertEquals(ana.toString(), sent.get("conductor_id").asText());
        assertEquals("aceptado", sent.get("respuesta").asText());
        assertEquals("Bearer token-m3", M5.requests.getFirst().authorization());
        assertEquals("OCUPADO", estadoDeAna());
    }

    @Test @DisplayName("M5 no valida la aceptación (409), aunque tarde medio segundo: 409 TRANSICION_INVALIDA y sigue PENDIENTE")
    void m5RefusesAcceptanceIs409AndStaysPending() throws Exception {
        UUID s = idOf(deliver(oferta(UUID.randomUUID(), UUID.randomUUID(), vence(30))));
        M5.status.set(409);
        // M5 lento pero dentro del límite del contrato (2 s): su respuesta vale. Con un límite de prueba de 300 ms esta
        // prueba fallaba en el CI de GitHub (502), porque la primera respuesta completa de M5 tardó más en esa máquina.
        M5.delayMs.set(500);
        answer(s, "ACEPTADO").andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("TRANSICION_INVALIDA"));
        mvc.perform(get("/api/v1/conductores/" + ana + "/solicitudes").with(user(subject))).andExpect(jsonPath("$[0].estado").value("PENDIENTE"));
        assertEquals("DISPONIBLE", estadoDeAna());
    }

    @Test @DisplayName("M5 tarda más que el límite: 502 M5_NO_DISPONIBLE, sigue PENDIENTE y Ana DISPONIBLE")
    void slowM5MeansBadGatewayAndNothingChanges() throws Exception {
        UUID s = idOf(deliver(oferta(UUID.randomUUID(), UUID.randomUUID(), vence(30))));
        int outboxBefore = jdbc.queryForObject("select count(*) from outbox", Integer.class);
        M5.delayMs.set(3000); // más que el límite de 2 s
        answer(s, "ACEPTADO").andExpect(status().isBadGateway()).andExpect(jsonPath("$.codigo").value("M5_NO_DISPONIBLE"));
        mvc.perform(get("/api/v1/conductores/" + ana + "/solicitudes").with(user(subject))).andExpect(jsonPath("$[0].estado").value("PENDIENTE"));
        assertEquals("DISPONIBLE", estadoDeAna());
        assertEquals(outboxBefore, jdbc.queryForObject("select count(*) from outbox", Integer.class));
    }

    @Test @DisplayName("Oferta vencida: 410 SOLICITUD_VENCIDA; responder dos veces: 409")
    void expiredIs410AndAnsweringTwiceIs409() throws Exception {
        UUID s = idOf(deliver(oferta(UUID.randomUUID(), UUID.randomUUID(), vence(30))));
        answer(s, "RECHAZADO").andExpect(status().isOk());
        answer(s, "ACEPTADO").andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("TRANSICION_INVALIDA"));
        UUID vieja = idOf(deliver(oferta(UUID.randomUUID(), UUID.randomUUID(), vence(30))));
        jdbc.update("update driver_offers set vence_en=? where id=?", java.sql.Timestamp.from(Instant.now().minusSeconds(1)), vieja);
        answer(vieja, "ACEPTADO").andExpect(status().isGone()).andExpect(jsonPath("$.codigo").value("SOLICITUD_VENCIDA"));
    }

    @Test @DisplayName("Respuesta inválida: 400; solicitud inexistente: 404")
    void invalidAnswerOrUnknownOffer() throws Exception {
        UUID s = idOf(deliver(oferta(UUID.randomUUID(), UUID.randomUUID(), vence(30))));
        answer(s, "TAL_VEZ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"));
        answer(UUID.randomUUID(), "ACEPTADO").andExpect(status().isNotFound()).andExpect(jsonPath("$.codigo").value("NO_ENCONTRADO"));
    }

    @Test @DisplayName("Listar con ?estado= filtra; un estado fuera del enum da 400")
    void listFiltersByEstado() throws Exception {
        UUID s = idOf(deliver(oferta(UUID.randomUUID(), UUID.randomUUID(), vence(30))));
        answer(s, "RECHAZADO");
        deliver(oferta(UUID.randomUUID(), UUID.randomUUID(), vence(30)));
        mvc.perform(get("/api/v1/conductores/" + ana + "/solicitudes?estado=PENDIENTE").with(user(subject)))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].estado").value("PENDIENTE"));
        mvc.perform(get("/api/v1/conductores/" + ana + "/solicitudes?estado=OTRO").with(user(subject))).andExpect(status().isBadRequest());
    }

    /** M5 simulado: 200 {"repetida":false} por defecto; se le puede pedir otro código o una demora. */
    static final class FakeM5 {
        record Received(String path, String authorization, String body) {}
        final HttpServer server; final List<Received> requests = new CopyOnWriteArrayList<>();
        final AtomicInteger status = new AtomicInteger(200), delayMs = new AtomicInteger(0);
        private FakeM5(HttpServer server) { this.server = server; }
        static FakeM5 start() {
            try {
                var fake = new FakeM5(HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0));
                fake.server.createContext("/api/v1/ofertas", e -> {
                    fake.requests.add(new Received(e.getRequestURI().getPath(), e.getRequestHeaders().getFirst("Authorization"),
                            new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
                    try { Thread.sleep(fake.delayMs.get()); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
                    byte[] body = (fake.status.get() == 200 ? "{\"repetida\":false}" : "{\"type\":\"urn:m5\",\"title\":\"x\",\"status\":" + fake.status.get() + "}")
                            .getBytes(StandardCharsets.UTF_8);
                    e.getResponseHeaders().set("Content-Type", fake.status.get() == 200 ? "application/json" : "application/problem+json");
                    try { e.sendResponseHeaders(fake.status.get(), body.length); e.getResponseBody().write(body); } catch (java.io.IOException closed) { }
                    e.close();
                });
                // Un hilo por pedido: la prueba de demora no tiene que bloquear a las siguientes.
                fake.server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
                fake.server.start();
                return fake;
            } catch (java.io.IOException ex) { throw new IllegalStateException(ex); }
        }
        String baseUrl() { return "http://127.0.0.1:" + server.getAddress().getPort(); }
        void reset() { requests.clear(); status.set(200); delayMs.set(0); }
    }
}
