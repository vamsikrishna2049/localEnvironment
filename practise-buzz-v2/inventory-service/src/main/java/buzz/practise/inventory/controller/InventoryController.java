package buzz.practise.inventory.controller;

import buzz.practise.inventory.dto.InventoryDtos.CreateItemRequest;
import buzz.practise.inventory.dto.InventoryDtos.ItemResponse;
import buzz.practise.inventory.dto.InventoryDtos.StockAdjustRequest;
import buzz.practise.inventory.service.InventoryService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/inventory")
public class InventoryController {

    private final InventoryService service;

    public InventoryController(InventoryService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<List<ItemResponse>> listAll(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "50") int size
    ) {
        Page<ItemResponse> result = service.listAll(page, size);
        return ResponseEntity.ok()
            .header("X-Total-Count", String.valueOf(result.getTotalElements()))
            .header("X-Page", String.valueOf(result.getNumber()))
            .header("X-Page-Size", String.valueOf(result.getSize()))
            .body(result.getContent());
    }

    @GetMapping("/{sku}")
    public ItemResponse getBySku(@PathVariable String sku) {
        return service.getBySku(sku);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('INVENTORY_ADMIN')")
    public ItemResponse create(@Valid @RequestBody CreateItemRequest request) {
        return service.create(request);
    }

    @PostMapping("/{sku}/reserve")
    @PreAuthorize("hasAnyRole('INVENTORY_ADMIN', 'ORDER_USER')")
    public ItemResponse reserve(
        @PathVariable String sku,
        @Valid @RequestBody StockAdjustRequest request,
        @RequestHeader("Idempotency-Key") String idempotencyKey
    ) {
        return service.reserve(sku, request.quantity(), idempotencyKey);
    }

    @PostMapping("/{sku}/release")
    @PreAuthorize("hasAnyRole('INVENTORY_ADMIN', 'ORDER_USER')")
    public ItemResponse release(
        @PathVariable String sku,
        @Valid @RequestBody StockAdjustRequest request,
        @RequestHeader("Idempotency-Key") String idempotencyKey
    ) {
        return service.release(sku, request.quantity(), idempotencyKey);
    }
}
