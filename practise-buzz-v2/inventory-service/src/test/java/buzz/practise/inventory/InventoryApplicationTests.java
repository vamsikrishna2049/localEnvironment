package buzz.practise.inventory;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import buzz.practise.inventory.security.LocalJwtService;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class InventoryApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LocalJwtService jwtService;

    @Test
    void rejectsUnauthenticatedAndNonAdminCreate() throws Exception {
        String body = "{\"sku\":\"SKU-AUTH-1\",\"name\":\"Widget\",\"availableQty\":5,\"unitPriceCents\":100}";

        mockMvc.perform(post("/api/v1/inventory")
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isUnauthorized());

        String buyerBearer = "Bearer " + jwtService.issueToken("buyer", List.of("ORDER_USER"));
        mockMvc.perform(post("/api/v1/inventory")
                .header(HttpHeaders.AUTHORIZATION, buyerBearer)
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isForbidden());
    }

    @Test
    void localLoginRejectsBadPasswordAndAcceptsValidCredentials() throws Exception {
        mockMvc.perform(post("/api/v1/auth/local-login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"admin\",\"password\":\"wrong\"}"))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/local-login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"admin\",\"password\":\"admin-test-password\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void createDuplicateIdempotentReserveAndStrictReleaseChecks() throws Exception {
        String adminBearer = "Bearer " + jwtService.issueToken("admin", List.of("INVENTORY_ADMIN", "ORDER_USER"));
        String body = "{\"sku\":\"SKU-IDEM-1\",\"name\":\"Idem Widget\",\"availableQty\":10,\"unitPriceCents\":500}";

        mockMvc.perform(post("/api/v1/inventory")
                .header(HttpHeaders.AUTHORIZATION, adminBearer)
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated());

        // Duplicate SKU returns 409 Conflict
        mockMvc.perform(post("/api/v1/inventory")
                .header(HttpHeaders.AUTHORIZATION, adminBearer)
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isConflict());

        // Reserve with Idempotency-Key
        mockMvc.perform(post("/api/v1/inventory/SKU-IDEM-1/reserve")
                .header(HttpHeaders.AUTHORIZATION, adminBearer)
                .header("Idempotency-Key", "res-key-001")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":4}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.availableQty").value(6))
            .andExpect(jsonPath("$.reservedQty").value(4));

        // Replay same Idempotency-Key must NOT double-decrement
        mockMvc.perform(post("/api/v1/inventory/SKU-IDEM-1/reserve")
                .header(HttpHeaders.AUTHORIZATION, adminBearer)
                .header("Idempotency-Key", "res-key-001")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":4}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.availableQty").value(6));

        // Over-release (> reservedQty) must return 409 Conflict, not silently clamp
        mockMvc.perform(post("/api/v1/inventory/SKU-IDEM-1/release")
                .header(HttpHeaders.AUTHORIZATION, adminBearer)
                .header("Idempotency-Key", "rel-over-001")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":9}"))
            .andExpect(status().isConflict());

        // Valid release succeeds
        mockMvc.perform(post("/api/v1/inventory/SKU-IDEM-1/release")
                .header(HttpHeaders.AUTHORIZATION, adminBearer)
                .header("Idempotency-Key", "rel-ok-001")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":4}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.availableQty").value(10))
            .andExpect(jsonPath("$.reservedQty").value(0));
    }

    @Test
    void readinessProbeIsAccessible() throws Exception {
        mockMvc.perform(get("/actuator/health/readiness"))
            .andExpect(status().isOk());
    }

    @Test
    void sanitizesInvalidCorrelationIdAndReturnsPaginationHeaders() throws Exception {
        String badCorr = "bad\r\ninjected-header";
        mockMvc.perform(get("/api/v1/inventory?page=0&size=10")
                .header("X-Correlation-Id", badCorr))
            .andExpect(status().isOk())
            .andExpect(header().exists("X-Total-Count"))
            .andExpect(header().string("X-Correlation-Id", Matchers.not(Matchers.containsString("\n"))))
            .andExpect(header().string("X-Correlation-Id", Matchers.not(badCorr)));
    }

    @Test
    void rejectsInvalidIdempotencyKeyAndMismatchedReplayAndNormalizesSku() throws Exception {
        String adminBearer = "Bearer " + jwtService.issueToken("admin", List.of("INVENTORY_ADMIN", "ORDER_USER"));
        String body = "{\"sku\":\"sku-low-1\",\"name\":\"Lower Widget\",\"availableQty\":5,\"unitPriceCents\":200}";

        mockMvc.perform(post("/api/v1/inventory")
                .header(HttpHeaders.AUTHORIZATION, adminBearer)
                .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.sku").value("SKU-LOW-1"));

        mockMvc.perform(post("/api/v1/inventory/SKU-LOW-1/reserve")
                .header(HttpHeaders.AUTHORIZATION, adminBearer)
                .header("Idempotency-Key", "bad key with spaces")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":1}"))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/inventory/SKU-LOW-1/reserve")
                .header(HttpHeaders.AUTHORIZATION, adminBearer)
                .header("Idempotency-Key", "idem-mismatch-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":1}"))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/inventory/SKU-LOW-1/reserve")
                .header(HttpHeaders.AUTHORIZATION, adminBearer)
                .header("Idempotency-Key", "idem-mismatch-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"quantity\":2}"))
            .andExpect(status().isConflict());
    }
}
