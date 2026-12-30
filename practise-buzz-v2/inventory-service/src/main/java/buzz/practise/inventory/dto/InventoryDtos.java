package buzz.practise.inventory.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class InventoryDtos {

    private InventoryDtos() {
    }

    public record CreateItemRequest(
        @NotBlank
        @Pattern(regexp = "^[A-Za-z0-9-]{3,64}$", message = "SKU must be 3-64 alphanumeric or hyphen chars")
        String sku,
        @NotBlank
        @Size(max = 160)
        @Pattern(regexp = "^[^<>\"']+$", message = "Name must not contain HTML angle brackets or quotes")
        String name,
        @NotNull @Min(0) @Max(1000000) Integer availableQty,
        @NotNull @Min(0) @Max(100000000) Integer unitPriceCents
    ) {
    }

    public record StockAdjustRequest(
        @NotNull @Min(1) @Max(1000) Integer quantity
    ) {
    }

    public record ItemResponse(
        Long id,
        String sku,
        String name,
        Integer availableQty,
        Integer reservedQty,
        Integer unitPriceCents,
        Instant updatedAt
    ) {
    }

    public record LocalLoginRequest(
        @NotBlank @Size(max = 64) String username,
        @NotBlank @Size(max = 256) String password
    ) {
    }

    public record TokenResponse(
        String token,
        String tokenType,
        long expiresInSeconds,
        String[] roles
    ) {
    }
}
