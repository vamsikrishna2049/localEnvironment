package buzz.practise.inventory.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Local/test-only JWT issuer. Completely excluded from dev/qa/prod via @Profile.
 */
@Component
@Profile({"local", "test"})
public class LocalJwtService {

    private final SecretKey signingKey;
    private final long expirationSeconds;

    public LocalJwtService(
        @Value("${app.security.local-jwt-secret}") String secret,
        @Value("${app.security.jwt-expiration-seconds:3600}") long expirationSeconds
    ) {
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalArgumentException("app.security.local-jwt-secret must be at least 32 bytes for HS256");
        }
        this.signingKey = Keys.hmacShaKeyFor(secretBytes);
        this.expirationSeconds = expirationSeconds;
    }

    public String issueToken(String subject, List<String> roles) {
        Instant now = Instant.now();
        return Jwts.builder()
            .subject(subject)
            .issuer("practise.buzz-local")
            .claim("roles", roles)
            .issuedAt(Date.from(now))
            .expiration(Date.from(now.plusSeconds(expirationSeconds)))
            .signWith(signingKey, Jwts.SIG.HS256)
            .compact();
    }

    public long getExpirationSeconds() {
        return expirationSeconds;
    }
}
