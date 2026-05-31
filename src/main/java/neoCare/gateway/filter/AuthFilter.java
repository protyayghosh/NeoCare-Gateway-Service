package neoCare.gateway.filter;

import io.jsonwebtoken.Claims;
import lombok.extern.slf4j.Slf4j;
import neoCare.gateway.jwt.JwtUtil;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Set;

/**
 * The single point of authentication and authorization for the platform.
 *
 * Validates the JWT, enforces per-route role rules, and forwards the caller's
 * identity to downstream services as trusted X-Auth-* headers (stripping any
 * client-supplied copies so they cannot be spoofed).
 */
@Slf4j
@Component
public class AuthFilter implements GlobalFilter, Ordered {

    private final JwtUtil jwtUtil;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    // Trusted identity headers injected for downstream services.
    public static final String H_EMAIL = "X-Auth-Email";
    public static final String H_ROLE = "X-Auth-Role";
    public static final String H_WORKER_ID = "X-Auth-WorkerId";

    // Paths that do not require a token (login/registration/email verification + actuator).
    private static final List<String> PUBLIC_PATHS = List.of(
            "/api/v1/auth/login",
            "/api/v1/auth/signup",
            "/api/v1/auth/doctor/signup",
            "/api/v1/auth/logout",
            "/api/v1/auth/verify-otp",
            "/actuator/**"
    );

    public AuthFilter(JwtUtil jwtUtil) {
        this.jwtUtil = jwtUtil;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();

        // CORS preflight never carries credentials — let it through.
        if (HttpMethod.OPTIONS.equals(request.getMethod())) {
            return chain.filter(exchange);
        }

        if (isPublic(path)) {
            return chain.filter(exchange);
        }

        String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            return deny(exchange, HttpStatus.UNAUTHORIZED, "Missing or invalid Authorization header");
        }

        String token = authHeader.substring(7);
        if (!jwtUtil.isValid(token)) {
            return deny(exchange, HttpStatus.UNAUTHORIZED, "Invalid or expired token");
        }

        Claims claims = jwtUtil.parse(token);
        String email = jwtUtil.extractEmail(claims);
        String role = jwtUtil.extractRole(claims);
        String workerId = jwtUtil.extractWorkerId(claims);

        if (!isAuthorized(path, role)) {
            return deny(exchange, HttpStatus.FORBIDDEN, "Insufficient role for this resource");
        }

        // Strip any client-supplied identity headers, then set the trusted ones.
        ServerHttpRequest mutated = request.mutate()
                .headers(h -> {
                    h.remove(H_EMAIL);
                    h.remove(H_ROLE);
                    h.remove(H_WORKER_ID);
                    if (email != null) h.set(H_EMAIL, email);
                    if (role != null) h.set(H_ROLE, role);
                    if (workerId != null) h.set(H_WORKER_ID, workerId);
                })
                .build();

        return chain.filter(exchange.mutate().request(mutated).build());
    }

    private boolean isPublic(String path) {
        return PUBLIC_PATHS.stream().anyMatch(p -> pathMatcher.match(p, path));
    }

    /**
     * Replicates the per-route role rules that previously lived in each service's
     * SecurityConfig. Any path not listed only requires authentication.
     */
    private boolean isAuthorized(String path, String role) {
        if (role == null) return false;

        if (pathMatcher.match("/api/v1/admin/**", path)) {
            return role.equals("ADMIN");
        }
        if (pathMatcher.match("/api/v1/visits/unreviewed", path)
                || pathMatcher.match("/api/v1/visits/*/remarks", path)) {
            return role.equals("DOCTOR");
        }
        if (pathMatcher.match("/api/v1/visits/add", path)
                || pathMatcher.match("/api/v1/visits/get", path)) {
            return role.equals("WORKER");
        }
        if (pathMatcher.match("/api/v1/visits/baby/**", path)) {
            return Set.of("WORKER", "DOCTOR").contains(role);
        }
        if (pathMatcher.match("/api/v1/babies/**", path)) {
            return Set.of("WORKER", "ADMIN", "DOCTOR").contains(role);
        }
        if (pathMatcher.match("/api/v1/vaccine/status", path)) {
            return role.equals("DOCTOR");
        }
        // Everything else: authenticated is enough.
        return true;
    }

    private Mono<Void> deny(ServerWebExchange exchange, HttpStatus status, String reason) {
        log.warn("Denied {} {} -> {} ({})", exchange.getRequest().getMethod(),
                exchange.getRequest().getURI().getPath(), status.value(), reason);
        exchange.getResponse().setStatusCode(status);
        return exchange.getResponse().setComplete();
    }

    @Override
    public int getOrder() {
        // Run before the routing filter so identity headers are present downstream.
        return -1;
    }
}
