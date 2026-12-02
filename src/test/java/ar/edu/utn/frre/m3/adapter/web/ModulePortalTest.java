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

    static ModulePortal portal(ModuleHealthClient health, String m1Health, String m4Health) {
        return new ModulePortal(health, "http://localhost:8080/admin/", "http://localhost:8080/realms/ds/account/",
                m1Health, "http://localhost:8004/docs", m4Health);
    }

    @Test void showsM1M3AndM4WithTheirLinksAndLiveStatus() {
        var modules = portal(new FakeHealth("http://keycloak:8080/certs"), "http://keycloak:8080/certs", "http://m4:8000/health/ready")
                .modules("/oauth2/authorization/keycloak");

        assertEquals(List.of("M1", "M3", "M4"), modules.stream().map(ModulePortal.Module::code).toList());
        assertEquals(ModulePortal.Status.UP, modules.get(0).status());
        assertEquals(ModulePortal.Status.UP, modules.get(1).status());
        assertEquals(ModulePortal.Status.DOWN, modules.get(2).status());
        assertEquals("Sin respuesta", modules.get(2).statusLabel());
        assertEquals(List.of("Consola de administración", "Mi cuenta"), modules.get(0).links().stream().map(ModulePortal.Link::label).toList());
        assertEquals("/oauth2/authorization/keycloak", modules.get(1).links().get(0).url());
        assertFalse(modules.get(1).links().get(0).external());
        assertEquals("http://localhost:8004/docs", modules.get(2).links().get(0).url());
    }

    @Test void missingHealthUrlIsNotConfiguredAndRelativeLinksAreDropped() {
        var portal = new ModulePortal(new FakeHealth(), "", "/account/", "", "http://localhost:8004/docs", "not a url");
        var modules = portal.modules("/login/m1");

        assertEquals(ModulePortal.Status.NOT_CONFIGURED, modules.get(0).status());
        assertEquals("Sin configurar", modules.get(0).statusLabel());
        assertTrue(modules.get(0).links().isEmpty(), "blank or relative M1 URLs must not render broken links");
        assertEquals(ModulePortal.Status.NOT_CONFIGURED, modules.get(2).status());
        assertEquals("/login/m1", modules.get(1).links().get(0).url());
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
