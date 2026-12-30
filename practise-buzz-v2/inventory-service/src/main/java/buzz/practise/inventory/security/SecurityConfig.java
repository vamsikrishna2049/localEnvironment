package buzz.practise.inventory.security;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.convert.converter.Converter;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final String allowedOrigins;
    private final boolean swaggerEnabled;
    private final boolean localAuthEnabled;

    public SecurityConfig(
        @Value("${app.security.cors-allowed-origins}") String allowedOrigins,
        @Value("${springdoc.swagger-ui.enabled:false}") boolean swaggerEnabled,
        Environment environment
    ) {
        this.allowedOrigins = allowedOrigins;
        this.swaggerEnabled = swaggerEnabled;
        this.localAuthEnabled = environment.acceptsProfiles(Profiles.of("local", "test"));
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> {
                auth.requestMatchers("/actuator/health/**", "/actuator/info", "/actuator/prometheus").permitAll();
                if (swaggerEnabled) {
                    auth.requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll();
                }
                if (localAuthEnabled) {
                    auth.requestMatchers(HttpMethod.POST, "/api/v1/auth/local-login").permitAll();
                }
                auth.requestMatchers(HttpMethod.GET, "/api/v1/inventory/**").permitAll();
                auth.anyRequest().authenticated();
            })
            .oauth2ResourceServer(oauth2 -> oauth2
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
            )
            .build();
    }

    @Bean
    @Profile({"local", "test"})
    public JwtDecoder localHmacJwtDecoder(@Value("${app.security.local-jwt-secret}") String secret) {
        byte[] secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalArgumentException("app.security.local-jwt-secret must be at least 32 bytes for HS256");
        }
        SecretKey key = new SecretKeySpec(secretBytes, "HmacSHA256");
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator()));
        return decoder;
    }

    @Bean
    @Profile("!local & !test")
    public JwtDecoder oidcJwtDecoder(
        @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwkSetUri,
        @Value("${app.security.oidc-issuer-uri}") String issuerUri,
        @Value("${app.security.oidc-audience}") String expectedAudience
    ) {
        if (jwkSetUri == null || jwkSetUri.isBlank()) {
            throw new IllegalStateException("spring.security.oauth2.resourceserver.jwt.jwk-set-uri must be set");
        }
        if (issuerUri == null || issuerUri.isBlank()) {
            throw new IllegalStateException("app.security.oidc-issuer-uri must be set");
        }
        if (expectedAudience == null || expectedAudience.isBlank()) {
            throw new IllegalStateException("app.security.oidc-audience must be set");
        }
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
        List<OAuth2TokenValidator<Jwt>> validators = List.of(
            JwtValidators.createDefaultWithIssuer(issuerUri.trim()),
            new AudienceOrClientIdValidator(expectedAudience.trim())
        );
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
        return decoder;
    }

    static class AudienceOrClientIdValidator implements OAuth2TokenValidator<Jwt> {
        private static final OAuth2Error INVALID_AUD = new OAuth2Error(
            "invalid_token", "JWT missing required audience", null
        );
        private final String expectedAudience;

        AudienceOrClientIdValidator(String expectedAudience) {
            this.expectedAudience = expectedAudience;
        }

        @Override
        public OAuth2TokenValidatorResult validate(Jwt jwt) {
            List<String> aud = jwt.getAudience();
            if (aud != null && aud.contains(expectedAudience)) {
                return OAuth2TokenValidatorResult.success();
            }
            String clientId = jwt.getClaimAsString("client_id");
            if (expectedAudience.equals(clientId)) {
                return OAuth2TokenValidatorResult.success();
            }
            return OAuth2TokenValidatorResult.failure(INVALID_AUD);
        }
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new RolesClaimConverter());
        return converter;
    }

    static class RolesClaimConverter implements Converter<Jwt, Collection<GrantedAuthority>> {
        @Override
        public Collection<GrantedAuthority> convert(Jwt jwt) {
            List<GrantedAuthority> authorities = new ArrayList<>();
            for (String claimName : List.of("roles", "cognito:groups")) {
                List<String> values = jwt.getClaimAsStringList(claimName);
                if (values != null) {
                    for (String role : values) {
                        if (role != null && !role.isBlank()) {
                            String upper = role.trim().toUpperCase(Locale.ROOT);
                            String normalized = upper.startsWith("ROLE_") ? upper : "ROLE_" + upper;
                            authorities.add(new SimpleGrantedAuthority(normalized));
                        }
                    }
                }
            }
            return authorities;
        }
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(Arrays.stream(allowedOrigins.split(",")).map(String::trim).toList());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key", "X-Correlation-Id"));
        config.setExposedHeaders(
            List.of("X-Correlation-Id", "X-App-Version", "X-Total-Count", "X-Page", "X-Page-Size")
        );
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
