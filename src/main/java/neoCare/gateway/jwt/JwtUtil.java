package neoCare.gateway.jwt;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;

/**
 * Centralized JWT verification for the gateway. Mirrors the HS256 scheme the
 * authentication service uses to sign tokens (claims: sub=email, roles, workerId).
 */
@Slf4j
@Component
public class JwtUtil {

    @Value("${jwt.secret}")
    private String secretKey;

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(secretKey.getBytes());
    }

    public Claims parse(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public boolean isValid(String token) {
        try {
            Claims claims = parse(token);
            if (claims.getExpiration().before(new Date())) {
                log.warn("Token has expired");
                return false;
            }
            return true;
        } catch (Exception e) {
            log.error("Token validation failed: {}", e.getMessage());
            return false;
        }
    }

    public String extractEmail(Claims claims) {
        return claims.getSubject();
    }

    public String extractRole(Claims claims) {
        Object role = claims.get("roles");
        return role == null ? null : role.toString();
    }

    public String extractWorkerId(Claims claims) {
        Object workerId = claims.get("workerId");
        return workerId == null ? null : String.valueOf(((Number) workerId).longValue());
    }
}
