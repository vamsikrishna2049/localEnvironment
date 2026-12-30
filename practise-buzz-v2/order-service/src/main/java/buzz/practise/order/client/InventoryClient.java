package buzz.practise.order.client;

import buzz.practise.order.dto.OrderDtos.InventoryItemView;
import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@Component
public class InventoryClient {

    private static final Logger LOG = LoggerFactory.getLogger(InventoryClient.class);
    private final RestClient restClient;

    public InventoryClient(
        RestClient.Builder restClientBuilder,
        @Value("${app.inventory-base-url}") String baseUrl,
        @Value("${app.inventory-connect-timeout-ms:2000}") int connectTimeoutMs,
        @Value("${app.inventory-read-timeout-ms:5000}") int readTimeoutMs
    ) {
        HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(connectTimeoutMs))
            .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        this.restClient = restClientBuilder
            .baseUrl(baseUrl)
            .requestFactory(factory)
            .build();
    }

    @Bulkhead(name = "inventoryService")
    @CircuitBreaker(name = "inventoryService")
    @Retry(name = "inventoryService")
    public InventoryItemView reserveStock(String sku, int quantity, String bearerHeader, String idempotencyKey) {
        try {
            return restClient.post()
                .uri("/api/v1/inventory/{sku}/reserve", sku)
                .header(HttpHeaders.AUTHORIZATION, bearerHeader)
                .header("Idempotency-Key", idempotencyKey)
                .header("X-Correlation-Id", currentCorrelationId())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("quantity", quantity))
                .retrieve()
                .body(InventoryItemView.class);
        } catch (HttpClientErrorException ex) {
            LOG.warn("Inventory reserve rejected with status={} sku={}", ex.getStatusCode().value(), sku);
            throw mapClientError(ex, "Inventory reservation rejected");
        }
    }

    @Bulkhead(name = "inventoryService")
    @CircuitBreaker(name = "inventoryService")
    @Retry(name = "inventoryService")
    public void releaseStock(String sku, int quantity, String bearerHeader, String idempotencyKey) {
        try {
            restClient.post()
                .uri("/api/v1/inventory/{sku}/release", sku)
                .header(HttpHeaders.AUTHORIZATION, bearerHeader)
                .header("Idempotency-Key", idempotencyKey)
                .header("X-Correlation-Id", currentCorrelationId())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("quantity", quantity))
                .retrieve()
                .toBodilessEntity();
        } catch (HttpClientErrorException ex) {
            LOG.warn("Inventory release rejected with status={} sku={}", ex.getStatusCode().value(), sku);
            throw mapClientError(ex, "Inventory release rejected");
        }
    }

    private ResponseStatusException mapClientError(HttpClientErrorException ex, String prefix) {
        HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
        if (status == null) {
            status = HttpStatus.BAD_GATEWAY;
        }
        String reason = switch (status) {
            case NOT_FOUND -> prefix + ": SKU not found";
            case CONFLICT -> prefix + ": stock or idempotency conflict";
            case BAD_REQUEST -> prefix + ": invalid request";
            case UNAUTHORIZED, FORBIDDEN -> prefix + ": authorization failed";
            default -> prefix;
        };
        return new ResponseStatusException(status, reason);
    }

    private String currentCorrelationId() {
        String id = MDC.get("correlationId");
        return id != null ? id : "none";
    }
}
