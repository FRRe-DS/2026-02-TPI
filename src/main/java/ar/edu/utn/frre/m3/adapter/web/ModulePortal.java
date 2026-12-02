package ar.edu.utn.frre.m3.adapter.web;

import ar.edu.utn.frre.m3.adapter.integration.ModuleHealthClient;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Module portal shown on the landing page: one card per module of the local environment (M1, M3, M4) with
 * its links and a live status. M1 and M4 are checked in parallel so the page waits at most one timeout.
 * Browser URLs (links) and health URLs are configured separately because inside Docker M3 reaches the
 * other modules by service name (keycloak:8080, m4:8000) while the browser uses localhost.
 */
@Component
public class ModulePortal {

    public enum Status { UP, DOWN, NOT_CONFIGURED }

    public record Link(String label, String url, boolean external) {}

    public record Module(String code, String name, String description, Status status, List<Link> links) {
        public String statusLabel() {
            return switch (status) {
                case UP -> "En línea";
                case DOWN -> "Sin respuesta";
                case NOT_CONFIGURED -> "Sin configurar";
            };
        }
    }

    private final ModuleHealthClient health;
    private final String m1ConsoleUrl;
    private final String m1AccountUrl;
    private final String m1HealthUrl;
    private final String m4DocsUrl;
    private final String m4HealthUrl;

    public ModulePortal(ModuleHealthClient health,
            @Value("${app.modules.m1-console-url:}") String m1ConsoleUrl,
            @Value("${app.modules.m1-account-url:}") String m1AccountUrl,
            @Value("${app.modules.m1-health-url:}") String m1HealthUrl,
            @Value("${app.modules.m4-docs-url:}") String m4DocsUrl,
            @Value("${app.modules.m4-health-url:}") String m4HealthUrl) {
        this.health = health;
        this.m1ConsoleUrl = m1ConsoleUrl;
        this.m1AccountUrl = m1AccountUrl;
        this.m1HealthUrl = m1HealthUrl;
        this.m4DocsUrl = m4DocsUrl;
        this.m4HealthUrl = m4HealthUrl;
    }

    /** @param m3LoginPath where the M3 card sends the user (the M1 login flow, or the local fallback). */
    public List<Module> modules(String m3LoginPath) {
        CompletableFuture<Status> m1 = check(m1HealthUrl);
        CompletableFuture<Status> m4 = check(m4HealthUrl);
        return List.of(
                new Module("M1", "Identidad", "Keycloak: inicio de sesión, roles y tokens de servicio", m1.join(),
                        links(new Link("Consola de administración", m1ConsoleUrl, true),
                              new Link("Mi cuenta", m1AccountUrl, true))),
                new Module("M3", "Conductores y vehículos", "Este módulo: perfil, vehículos, documentos y habilitación",
                        Status.UP, List.of(new Link("Ingresar con M1", m3LoginPath, false))),
                new Module("M4", "Ubicación y disponibilidad", "API de estado operativo y ubicación de conductores",
                        m4.join(), links(new Link("Documentación de la API", m4DocsUrl, true))));
    }

    private CompletableFuture<Status> check(String url) {
        if (!ModuleHealthClient.isAbsoluteHttpUrl(url)) return CompletableFuture.completedFuture(Status.NOT_CONFIGURED);
        return health.isUp(url.trim()).thenApply(up -> up ? Status.UP : Status.DOWN);
    }

    /** Links without a usable absolute URL are left out instead of rendering a broken anchor. */
    private static List<Link> links(Link... candidates) {
        List<Link> result = new ArrayList<>();
        for (Link link : candidates) {
            if (ModuleHealthClient.isAbsoluteHttpUrl(link.url())) result.add(new Link(link.label(), link.url().trim(), link.external()));
        }
        return List.copyOf(result);
    }
}
