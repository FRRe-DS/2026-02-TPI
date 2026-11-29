package ar.edu.utn.frre.m3.adapter.security;

import ar.edu.utn.frre.m3.application.exception.DriverAccessDeniedException;
import ar.edu.utn.frre.m3.application.port.out.CurrentPrincipalPort;
import ar.edu.utn.frre.m3.application.usecase.DriverAccessService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Quién puede usar cada operación del contrato M3 2.0.0. Roles del contrato: {@code conductor} (sólo sus datos,
 * identificado por el claim {@code id_conductor} o por el sujeto del token), {@code operador} y {@code servicio}
 * (cuentas técnicas de M4, M5 y M6; también se aceptan los roles del realm compartido).
 *
 * <p>{@link #authorize} devuelve {@code false} si la ruta no es del contrato (la decide el filtro como antes) y
 * {@code true} si es del contrato y quedó autorizada; si no corresponde, lanza {@link DriverAccessDeniedException}.
 * Un conductor inexistente lo informa {@code DriverAccessService} con {@code DriverNotFoundException}.
 */
public class ContractAccessRules {

    private static final String UUID_RE = "([0-9a-fA-F-]{36})";
    /** Lecturas de un conductor: estado, ubicación y vehículo (M4, M5 y el propio conductor). */
    /** Estado que informa el propio conductor (o un operador): {@code PATCH /conductores/{id}/estado}. */
    private static final Pattern DRIVER_STATE = Pattern.compile("^/api/v1/conductores/" + UUID_RE + "/estado$");
    /** Ofertas de M5: individual del contrato y lote acordado con M5 (sólo la identidad de servicio de M5). */
    private static final Pattern OFFER_DELIVERY = Pattern.compile("^/api/v1/conductores/" + UUID_RE + "/solicitudes$");
    private static final Pattern OFFER_BATCH = Pattern.compile("^/api/v1/solicitudes/ofertas/lotes$");
    /** Respuesta del conductor a una oferta: el dueño lo verifica el caso de uso. */
    private static final Pattern OFFER_ANSWER = Pattern.compile("^/api/v1/solicitudes/" + UUID_RE + "$");
    /** Calificación al conductor: la registra M6 con su identidad de servicio. */
    private static final Pattern DRIVER_RATING = Pattern.compile("^/api/v1/conductores/" + UUID_RE + "/calificaciones$");
    /** Directorio: GET /conductores (operador o servicio) y GET /conductores/{id} (también el propio conductor). */
    private static final Pattern DRIVER_LIST = Pattern.compile("^/api/v1/conductores/?$");
    private static final Pattern DRIVER_ONE = Pattern.compile("^/api/v1/conductores/" + UUID_RE + "$");
    private static final Pattern DRIVER_READ = Pattern.compile("^/api/v1/conductores/" + UUID_RE + "/(?:estado|ubicacion|vehiculos/[0-9a-fA-F-]{36})$");

    private final CurrentPrincipalPort principal;
    private final DriverAccessService access;
    private final Set<String> serviceRoles;
    private final boolean developmentMode;
    private final Set<String> offerRoles;

    public ContractAccessRules(CurrentPrincipalPort principal, DriverAccessService access, Set<String> serviceRoles) {
        this(principal, access, serviceRoles, false);
    }

    public ContractAccessRules(CurrentPrincipalPort principal, DriverAccessService access, Set<String> serviceRoles, boolean developmentMode) {
        this(principal, access, serviceRoles, developmentMode, Set.of("SERVICIO", "solicitud-be"));
    }

    /**
     * @param developmentMode en modo desarrollo (perfiles local/demo/test) no se exige rol, igual que el resto del filtro
     * @param offerRoles      roles con los que M5 entrega ofertas ({@code SERVICIO}, {@code solicitud-be})
     */
    public ContractAccessRules(CurrentPrincipalPort principal, DriverAccessService access, Set<String> serviceRoles,
            boolean developmentMode, Set<String> offerRoles) {
        this.offerRoles = Set.copyOf(offerRoles);
        this.principal = principal;
        this.access = access;
        this.serviceRoles = Set.copyOf(serviceRoles);
        this.developmentMode = developmentMode;
    }

    public boolean authorize(HttpServletRequest request) {
        String path = request.getRequestURI();
        String method = request.getMethod();
        if ("GET".equals(method) && DRIVER_LIST.matcher(path).matches()) {
            if (isService() || developmentMode) return true;
            if (!access.operator()) throw new DriverAccessDeniedException("Sólo un operador o un servicio puede listar conductores.");
            return true;
        }
        Matcher one = DRIVER_ONE.matcher(path);
        if ("GET".equals(method) && one.matches()) {
            if (isService()) return true;
            requireHuman();
            access.driver(UUID.fromString(one.group(1)));
            return true;
        }
        Matcher read = DRIVER_READ.matcher(path);
        if (read.matches() && "GET".equals(method)) {
            if (isService()) return true;
            requireHuman();
            access.driver(UUID.fromString(read.group(1)));
            return true;
        }
        if ("POST".equals(method) && (OFFER_BATCH.matcher(path).matches() || OFFER_DELIVERY.matcher(path).matches())) {
            if (!developmentMode && offerRoles.stream().noneMatch(principal::hasRole))
                throw new DriverAccessDeniedException("Sólo M5 entrega ofertas.");
            return true;
        }
        Matcher offers = OFFER_DELIVERY.matcher(path);
        if ("GET".equals(method) && offers.matches()) {
            requireHuman();
            access.driver(UUID.fromString(offers.group(1)));
            return true;
        }
        if ("POST".equals(method) && OFFER_ANSWER.matcher(path).matches()) {
            requireHuman();
            return true;
        }
        if ("POST".equals(method) && DRIVER_RATING.matcher(path).matches()) {
            if (!developmentMode && !isService()) throw new DriverAccessDeniedException("Las calificaciones las registra M6.");
            return true;
        }
        Matcher state = DRIVER_STATE.matcher(path);
        if (state.matches() && "PATCH".equals(method)) {
            requireHuman();
            access.driver(UUID.fromString(state.group(1)));
            return true;
        }
        return false;
    }

    boolean isService() {
        return serviceRoles.stream().anyMatch(principal::hasRole);
    }

    void requireHuman() {
        if (!developmentMode && !(principal.hasRole("DRIVER") || principal.hasRole("CONDUCTOR") || access.operator()))
            throw new DriverAccessDeniedException("La operación requiere un rol humano autorizado.");
    }
}
