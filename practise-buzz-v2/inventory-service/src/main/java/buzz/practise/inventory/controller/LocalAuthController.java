package buzz.practise.inventory.controller;

import buzz.practise.inventory.dto.InventoryDtos.LocalLoginRequest;
import buzz.practise.inventory.dto.InventoryDtos.TokenResponse;
import buzz.practise.inventory.security.LocalJwtService;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Local/test-only login endpoint validating configured demo credentials.
 * Never registered in dev, qa, or prod (where Amazon Cognito / OIDC IdP issues tokens).
 */
@RestController
@Profile({"local", "test"})
@RequestMapping("/api/v1/auth")
public class LocalAuthController {

    private final LocalJwtService jwtService;
    private final String adminPassword;
    private final String buyerPassword;

    public LocalAuthController(
        LocalJwtService jwtService,
        @Value("${app.security.local-users.admin-password}") String adminPassword,
        @Value("${app.security.local-users.buyer-password}") String buyerPassword
    ) {
        this.jwtService = jwtService;
        this.adminPassword = adminPassword;
        this.buyerPassword = buyerPassword;
    }

    @PostMapping("/local-login")
    public TokenResponse login(@Valid @RequestBody LocalLoginRequest request) {
        String user = request.username().trim();
        if ("admin".equals(user) && constantTimeEquals(request.password(), adminPassword)) {
            List<String> roles = List.of("INVENTORY_ADMIN", "ORDER_USER");
            return new TokenResponse(
                jwtService.issueToken(user, roles), "Bearer",
                jwtService.getExpirationSeconds(), roles.toArray(String[]::new)
            );
        }
        if ("buyer".equals(user) && constantTimeEquals(request.password(), buyerPassword)) {
            List<String> roles = List.of("ORDER_USER");
            return new TokenResponse(
                jwtService.issueToken(user, roles), "Bearer",
                jwtService.getExpirationSeconds(), roles.toArray(String[]::new)
            );
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
    }

    private boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(
            a.getBytes(StandardCharsets.UTF_8),
            b.getBytes(StandardCharsets.UTF_8)
        );
    }
}
