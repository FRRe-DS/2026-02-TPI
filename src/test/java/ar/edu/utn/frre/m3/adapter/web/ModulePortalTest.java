package ar.edu.utn.frre.m3.adapter.web;

import ar.edu.utn.frre.m3.adapter.integration.ModuleHealthClient;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ModulePortalTest {

    /** Health client that answers from a fixed set of "up" URLs, without network. */
    static class FakeHealth extends ModuleHealthClient {
        private final Set<String> up;
        FakeHealth(String... up) { super(100); this.up = Set.of(up); }
        @Override public CompletableFuture<Boolean> isUp(String url) { return CompletableFuture.completedFuture(up.contains(url)); }
    }

    @Test void m3IsFeaturedFirstAndEachModuleHasItsEntryToolsAndLiveStatus() {
        var portal = new ModulePortal(new FakeHealth("http://keycloak:8080/certs"), "http://localhost:8080/admin/",
                "http://localhost:8080/realms/ds/account/", "http://keycloak:8080/certs", "http://localhost:8004/docs",
                "http://m4:8000/health/ready", "http://localhost:8040/");
        var modules = portal.modules("/oauth2/authorization/keycloak");

        assertEquals(List.of("M3", "M1", "M4"), modules.stream().map(ModulePortal.Module::code).toList());
        var m3 = modules.get(0);
        assertTrue(m3.featured());
        assertEquals(ModulePortal.Status.UP, m3.status());
        assertEquals("/oauth2/authorization/keycloak", m3.entry().url());
        assertFalse(m3.entry().external());
        assertTrue(m3.tools().isEmpty());

        var m1 = modules.get(1);
        assertEquals(ModulePortal.Status.UP, m1.status());
        assertEquals("Ingresar a M1", m1.entry().label());
        assertEquals("http://localhost:8080/admin/", m1.entry().url());
        assertEquals(List.of("Mi cuenta"), m1.tools().stream().map(ModulePortal.Link::label).toList());

        var m4 = modules.get(2);
        assertEquals(ModulePortal.Status.DOWN, m4.status());
        assertEquals("Sin respuesta", m4.statusLabel());
        assertEquals("Ingresar a M4", m4.entry().label());
        assertEquals("http://localhost:8040/", m4.entry().url());
        assertTrue(m4.entry().external());
        assertEquals(List.of("Documentación de la API"), m4.tools().stream().map(ModulePortal.Link::label).toList());
    }

    @Test void missingHealthUrlIsNotConfiguredAndRelativeLinksAreDropped() {
        var portal = new ModulePortal(new FakeHealth(), "", "/account/", "", "", "not a url", "");
        var modules = portal.modules("/login/m1");

        var m1 = modules.get(1);
        assertEquals(ModulePortal.Status.NOT_CONFIGURED, m1.status());
        assertEquals("Sin configurar", m1.statusLabel());
        assertNull(m1.entry(), "a relative M1 URL must not render a broken link");
        assertTrue(m1.tools().isEmpty());
        assertNull(modules.get(2).entry());
        assertEquals(ModulePortal.Status.NOT_CONFIGURED, modules.get(2).status());
        assertEquals("/login/m1", modules.get(0).entry().url());
    }

    @Test void healthClientTreats2xxAsUpAndAnythingElseAsDown() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ok", exchange -> { exchange.sendResponseHeaders(200, -1); exchange.close(); });
        server.createContext("/fail", exchange -> { exchange.sendResponseHeaders(503, -1); exchange.close(); });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            var client = new ModuleHealthClient(2000);
            assertTrue(client.isUp(base + "/ok").join());
            assertFalse(client.isUp(base + "/fail").join());
            assertFalse(client.isUp("http://127.0.0.1:1/unreachable").join());
            assertFalse(client.isUp("").join());
            assertFalse(client.isUp("ftp://example.test/x").join());
        } finally {
            server.stop(0);
        }
    }
}
