package ar.edu.utn.frre.m3.adapter.web;

import ar.edu.utn.frre.m3.adapter.integration.ModuleHealthClient;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Modules of the local environment (M1, M3, M4) for the landing page and the module chooser (/ingresar).
 * Each module has one entry action (what "ingresar" means for it) and optional technical tools, plus a live
 * status. M1 and M4 are checked in parallel so a page waits at most one timeout.
 * Browser URLs (links) and health URLs are configured separately because inside Docker M3 reaches the
 * other modules by service name (keycloak:8080, m4:8000) while the browser uses localhost.
 */
@Component
public class ModulePortal {

    public enum Status { UP, DOWN, NOT_CONFIGURED }

    public record Link(String label, String url, boolean external) {}

    /**
     * @param entry    main action of the chooser, or null when its URL is not configured
     * @param tools    technical links for the landing side panel (admin console, API docs)
     * @param featured the module of this application, highlighted in the chooser
     */
    public record Module(String code, String name, String description, Status status, Link entry,
            List<Link> tools, boolean featured) {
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
    private final String m4FrontUrl;
    private final String m4HealthUrl;

    public ModulePortal(ModuleHealthClient health,
            @Value("${app.modules.m1-console-url:}") String m1ConsoleUrl,
            @Value("${app.modules.m1-account-url:}") String m1AccountUrl,
            @Value("${app.modules.m1-health-url:}") String m1HealthUrl,
            @Value("${app.modules.m4-docs-url:}") String m4DocsUrl,
            @Value("${app.modules.m4-health-url:}") String m4HealthUrl,
            @Value("${app.modules.m4-front-url:}") String m4FrontUrl) {
        this.health = health;
        this.m1ConsoleUrl = m1ConsoleUrl;
        this.m1AccountUrl = m1AccountUrl;
        this.m1HealthUrl = m1HealthUrl;
        this.m4DocsUrl = m4DocsUrl;
        this.m4HealthUrl = m4HealthUrl;
        this.m4FrontUrl = m4FrontUrl;
    }

    /** @param m3LoginPath where the M3 entry sends the user (the M1 login flow, or the local fallback). */
    public List<Module> modules(String m3LoginPath) {
        CompletableFuture<Status> m1 = check(m1HealthUrl);
        CompletableFuture<Status> m4 = check(m4HealthUrl);
        return List.of(
                new Module("M3", "Conductores y vehículos",
                        "Perfil, vehículos, documentos, habilitación y disponibilidad. Conductor u operador: M1 decide tu rol.",
                        Status.UP, new Link("Ingresar a M3", m3LoginPath, false), List.of(), true),
                new Module("M1", "Identidad",
                        "Consola de Keycloak: realm, clientes, usuarios y roles que usan todos los módulos.",
                        m1.join(), link("Ingresar a M1", m1ConsoleUrl),
                        links(link("Mi cuenta", m1AccountUrl)), false),
                new Module("M4", "Ubicación y disponibilidad",
                        "Front del grupo 03: mapa, estado operativo, conductores cercanos y rutas.",
                        m4.join(), link("Ingresar a M4", m4FrontUrl),
                        links(link("Documentación de la API", m4DocsUrl)), false));
    }

    private CompletableFuture<Status> check(String url) {
        if (!ModuleHealthClient.isAbsoluteHttpUrl(url)) return CompletableFuture.completedFuture(Status.NOT_CONFIGURED);
        return health.isUp(url.trim()).thenApply(up -> up ? Status.UP : Status.DOWN);
    }

    /** External link, or null when the URL is not an absolute http(s) URL (no broken anchors). */
    private static Link link(String label, String url) {
        return ModuleHealthClient.isAbsoluteHttpUrl(url) ? new Link(label, url.trim(), true) : null;
    }

    private static List<Link> links(Link... candidates) {
        List<Link> result = new ArrayList<>();
        for (Link link : candidates) if (link != null) result.add(link);
        return List.copyOf(result);
    }
}
