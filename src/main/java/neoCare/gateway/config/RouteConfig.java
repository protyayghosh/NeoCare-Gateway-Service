package neoCare.gateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Path-prefix routing to the backend services. Each URI is env-overridable so
 * the same build runs locally (localhost defaults) and in docker-compose
 * (service DNS names supplied via environment variables).
 */
@Configuration
public class RouteConfig {

    @Value("${gateway.uri.auth:http://localhost:8080}")
    private String authUri;

    @Value("${gateway.uri.baby:http://localhost:8082}")
    private String babyUri;

    @Value("${gateway.uri.vaccination:http://localhost:8083}")
    private String vaccinationUri;

    @Value("${gateway.uri.visit:http://localhost:8084}")
    private String visitUri;

    @Value("${gateway.uri.analysis:http://localhost:8085}")
    private String analysisUri;

    @Bean
    public RouteLocator routes(RouteLocatorBuilder builder) {
        return builder.routes()
                .route("authentication", r -> r.path("/api/v1/auth/**").uri(authUri))
                .route("baby-care", r -> r
                        .path("/api/v1/babies/**", "/api/v1/doctor/**", "/api/v1/admin/**")
                        .uri(babyUri))
                .route("vaccination", r -> r
                        .path("/api/v1/vaccine/**", "/api/v1/vaccinations/**")
                        .uri(vaccinationUri))
                .route("visit", r -> r.path("/api/v1/visits/**").uri(visitUri))
                .route("analysis", r -> r.path("/api/v1/analysis/**").uri(analysisUri))
                .build();
    }
}
