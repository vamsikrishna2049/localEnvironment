package buzz.practise.order.controller;

import buzz.practise.order.dto.OrderDtos.CreateOrderRequest;
import buzz.practise.order.dto.OrderDtos.OrderResponse;
import buzz.practise.order.service.OrderService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final OrderService service;

    public OrderController(OrderService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ORDER_USER', 'INVENTORY_ADMIN')")
    public ResponseEntity<List<OrderResponse>> listAll(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "50") int size,
        Authentication authentication
    ) {
        Page<OrderResponse> result = service.listForUser(authentication, page, size);
        return ResponseEntity.ok()
            .header("X-Total-Count", String.valueOf(result.getTotalElements()))
            .header("X-Page", String.valueOf(result.getNumber()))
            .header("X-Page-Size", String.valueOf(result.getSize()))
            .body(result.getContent());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ORDER_USER', 'INVENTORY_ADMIN')")
    public OrderResponse getById(@PathVariable Long id, Authentication authentication) {
        return service.getById(id, authentication);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ORDER_USER', 'INVENTORY_ADMIN')")
    public OrderResponse createOrder(
        @Valid @RequestBody CreateOrderRequest request,
        @RequestHeader(HttpHeaders.AUTHORIZATION) String bearerHeader,
        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
        Authentication authentication
    ) {
        return service.createOrder(request, bearerHeader, idempotencyKey, authentication);
    }

    @PatchMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ORDER_USER', 'INVENTORY_ADMIN')")
    public OrderResponse cancelOrder(
        @PathVariable Long id,
        @RequestHeader(HttpHeaders.AUTHORIZATION) String bearerHeader,
        Authentication authentication
    ) {
        return service.cancelOrder(id, bearerHeader, authentication);
    }
}
