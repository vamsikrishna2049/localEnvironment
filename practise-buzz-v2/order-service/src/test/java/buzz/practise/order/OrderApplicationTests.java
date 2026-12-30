package buzz.practise.order;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import buzz.practise.order.client.InventoryClient;
import buzz.practise.order.dto.OrderDtos.InventoryItemView;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private InventoryClient inventoryClient;

    private String bearerFor(String subject, List<String> roles) {
        var key = Keys.hmacShaKeyFor(
            "test-secret-key-at-least-32-characters-long-123456".getBytes(StandardCharsets.UTF_8)
        );
        return "Bearer " + Jwts.builder()
            .subject(subject)
            .claim("roles", roles)
            .issuedAt(Date.from(Instant.now()))
            .expiration(Date.from(Instant.now().plusSeconds(3600)))
            .signWith(key, Jwts.SIG.HS256)
            .compact();
    }

    @Test
    void rejectsUnauthenticatedAndExcessiveQuantity() throws Exception {
        mockMvc.perform(get("/api/v1/orders"))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/orders")
                .header(HttpHeaders.AUTHORIZATION, bearerFor("alice", List.of("ORDER_USER")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerEmail\":\"alice@practise.buzz\",\"sku\":\"SKU-LAPTOP-001\",\"quantity\":5000}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void createEnforcesOwnershipAndCancelsAtomically() throws Exception {
        when(inventoryClient.reserveStock(eq("SKU-LAPTOP-001"), eq(2), anyString(), anyString()))
            .thenReturn(new InventoryItemView("SKU-LAPTOP-001", "Laptop", 48, 149900));

        String aliceBearer = bearerFor("alice", List.of("ORDER_USER"));
        String bobBearer = bearerFor("bob", List.of("ORDER_USER"));

        String createdJson = mockMvc.perform(post("/api/v1/orders")
                .header(HttpHeaders.AUTHORIZATION, aliceBearer)
                .header("Idempotency-Key", "ord-idem-001")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerEmail\":\"alice@practise.buzz\",\"sku\":\"SKU-LAPTOP-001\",\"quantity\":2}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.ownerSubject").value("alice"))
            .andExpect(jsonPath("$.totalPriceCents").value(299800))
            .andReturn().getResponse().getContentAsString();

        long orderId = objectMapper.readTree(createdJson).get("id").asLong();

        // BOLA check: bob must receive 403 Forbidden on alice's order
        mockMvc.perform(get("/api/v1/orders/" + orderId)
                .header(HttpHeaders.AUTHORIZATION, bobBearer))
            .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/orders/" + orderId + "/cancel")
                .header(HttpHeaders.AUTHORIZATION, bobBearer))
            .andExpect(status().isForbidden());

        // Owner alice can cancel; stock release called with deterministic cancel key
        mockMvc.perform(patch("/api/v1/orders/" + orderId + "/cancel")
                .header(HttpHeaders.AUTHORIZATION, aliceBearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));

        verify(inventoryClient).releaseStock(eq("SKU-LAPTOP-001"), eq(2), anyString(), eq("cancel-" + orderId));
    }

    @Test
    void readinessProbeIsAccessible() throws Exception {
        mockMvc.perform(get("/actuator/health/readiness"))
            .andExpect(status().isOk());
    }

    @Test
    void rejectsOversizedEmailAndIdempotencyKeyAndMismatchedReplay() throws Exception {
        String aliceBearer = bearerFor("alice", List.of("ORDER_USER"));
        String longEmail = "a".repeat(155) + "@x.com";

        mockMvc.perform(post("/api/v1/orders")
                .header(HttpHeaders.AUTHORIZATION, aliceBearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerEmail\":\"" + longEmail + "\",\"sku\":\"SKU-LAPTOP-001\",\"quantity\":1}"))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/orders")
                .header(HttpHeaders.AUTHORIZATION, aliceBearer)
                .header("Idempotency-Key", "k".repeat(118))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerEmail\":\"alice@practise.buzz\",\"sku\":\"SKU-LAPTOP-001\",\"quantity\":1}"))
            .andExpect(status().isBadRequest());

        when(inventoryClient.reserveStock(eq("SKU-LAPTOP-001"), eq(1), anyString(), anyString()))
            .thenReturn(new InventoryItemView("SKU-LAPTOP-001", "Laptop", 49, 149900));

        mockMvc.perform(post("/api/v1/orders")
                .header(HttpHeaders.AUTHORIZATION, aliceBearer)
                .header("Idempotency-Key", "ord-replay-001")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerEmail\":\"alice@practise.buzz\",\"sku\":\"SKU-LAPTOP-001\",\"quantity\":1}"))
            .andExpect(status().isCreated());

        // Reusing same Idempotency-Key with different quantity must return 409 Conflict without compensating
        mockMvc.perform(post("/api/v1/orders")
                .header(HttpHeaders.AUTHORIZATION, aliceBearer)
                .header("Idempotency-Key", "ord-replay-001")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerEmail\":\"alice@practise.buzz\",\"sku\":\"SKU-LAPTOP-001\",\"quantity\":3}"))
            .andExpect(status().isConflict());

        verify(inventoryClient, never()).releaseStock(anyString(), anyInt(), anyString(), anyString());

        mockMvc.perform(get("/api/v1/orders")
                .header(HttpHeaders.AUTHORIZATION, aliceBearer))
            .andExpect(status().isOk())
            .andExpect(header().exists("X-Total-Count"));
    }

    @Test
    void cancelFailureRevertsStatusToConfirmedAndBulkheadReturns503() throws Exception {
        String aliceBearer = bearerFor("alice", List.of("ORDER_USER"));
        when(inventoryClient.reserveStock(eq("SKU-MONITOR-002"), eq(1), anyString(), anyString()))
            .thenReturn(new InventoryItemView("SKU-MONITOR-002", "Monitor", 10, 44900));

        String createdJson = mockMvc.perform(post("/api/v1/orders")
                .header(HttpHeaders.AUTHORIZATION, aliceBearer)
                .header("Idempotency-Key", "ord-revert-001")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"customerEmail\":\"alice@practise.buzz\",\"sku\":\"SKU-MONITOR-002\",\"quantity\":1}"))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        long orderId = objectMapper.readTree(createdJson).get("id").asLong();

        var bh = BulkheadRegistry.of(BulkheadConfig.ofDefaults()).bulkhead("test-bh");
        doThrow(BulkheadFullException.createBulkheadFullException(bh))
            .when(inventoryClient).releaseStock(eq("SKU-MONITOR-002"), eq(1), anyString(), eq("cancel-" + orderId));

        mockMvc.perform(patch("/api/v1/orders/" + orderId + "/cancel")
                .header(HttpHeaders.AUTHORIZATION, aliceBearer))
            .andExpect(status().isServiceUnavailable());

        // Order must have been reverted back to CONFIRMED after downstream failure
        mockMvc.perform(get("/api/v1/orders/" + orderId)
                .header(HttpHeaders.AUTHORIZATION, aliceBearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }
}
