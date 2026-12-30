package buzz.practise.order.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class OrderDtos {

    private OrderDtos() {
    }

    public record CreateOrderRequest(
        @NotBlank @Email @Size(max = 160) String customerEmail,
        @NotBlank
        @Pattern(regexp = "^[A-Za-z0-9-]{3,64}$", message = "Invalid SKU format")
        String sku,
        @NotNull @Min(1) @Max(1000) Integer quantity
    ) {
    }

    public record OrderResponse(
        Long id,
        String ownerSubject,
        String customerEmail,
        String sku,
        Integer quantity,
        Long totalPriceCents,
        String status,
        Instant createdAt
    ) {
    }

    public record InventoryItemView(
        String sku,
        String name,
        Integer availableQty,
        Integer unitPriceCents
    ) {
    }
}
