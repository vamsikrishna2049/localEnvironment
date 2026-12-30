package buzz.practise.inventory.service;
import java.time.Instant;


import buzz.practise.inventory.dto.InventoryDtos.CreateItemRequest;
import buzz.practise.inventory.dto.InventoryDtos.ItemResponse;
import buzz.practise.inventory.model.InventoryItem;
import buzz.practise.inventory.model.InventoryReservation;
import buzz.practise.inventory.repository.InventoryRepository;
import buzz.practise.inventory.repository.InventoryReservationRepository;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InventoryService {

    private static final Logger LOG = LoggerFactory.getLogger(InventoryService.class);
    private static final Pattern SAFE_KEY = Pattern.compile("^[A-Za-z0-9._:-]{1,128}$");
    private static final int MAX_PAGE_SIZE = 100;

    private final InventoryRepository repository;
    private final InventoryReservationRepository reservationRepository;
    private final TransactionTemplate transactionTemplate;

    public InventoryService(
        InventoryRepository repository,
        InventoryReservationRepository reservationRepository,
        TransactionTemplate transactionTemplate
    ) {
        this.repository = repository;
        this.reservationRepository = reservationRepository;
        this.transactionTemplate = transactionTemplate;
    }

    @Transactional(readOnly = true)
    public Page<ItemResponse> listAll(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by("sku").ascending());
        return repository.findAll(pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public ItemResponse getBySku(String sku) {
        String normalized = normalizeSku(sku);
        InventoryItem item = repository.findBySku(normalized)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "SKU not found: " + normalized));
        return toResponse(item);
    }

    @Transactional
    public ItemResponse create(CreateItemRequest request) {
        String normalizedSku = normalizeSku(request.sku());
        try {
            InventoryItem saved = repository.saveAndFlush(new InventoryItem(
                normalizedSku,
                request.name().trim(),
                request.availableQty(),
                request.unitPriceCents()
            ));
            LOG.info("Created inventory item sku={} qty={}", saved.getSku(), saved.getAvailableQty());
            return toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "SKU already exists: " + normalizedSku);
        }
    }

    public ItemResponse reserve(String rawSku, int quantity, String rawIdempotencyKey) {
        String sku = normalizeSku(rawSku);
        String idempotencyKey = validateAndTrimIdempotencyKey(rawIdempotencyKey);
        return executeStockOperation(sku, quantity, idempotencyKey, "RESERVE");
    }

    public ItemResponse release(String rawSku, int quantity, String rawIdempotencyKey) {
        String sku = normalizeSku(rawSku);
        String idempotencyKey = validateAndTrimIdempotencyKey(rawIdempotencyKey);
        return executeStockOperation(sku, quantity, idempotencyKey, "RELEASE");
    }

    private ItemResponse executeStockOperation(String sku, int quantity, String idempotencyKey, String operation) {
        Optional<InventoryReservation> existing = reservationRepository.findById(idempotencyKey);
        if (existing.isPresent()) {
            verifyIdempotentMatch(existing.get(), sku, quantity, operation);
            LOG.info("Idempotent replay op={} key={} sku={}", operation, idempotencyKey, sku);
            return getBySku(sku);
        }

        try {
            return transactionTemplate.execute(status -> {
                // Insert idempotency ledger first inside the same TX to detect concurrent duplicates cleanly.
                reservationRepository.saveAndFlush(
                    new InventoryReservation(idempotencyKey, sku, quantity, operation)
                );

                int updated = "RESERVE".equals(operation)
                    ? repository.atomicReserve(sku, quantity, Instant.now())
                    : repository.atomicRelease(sku, quantity, Instant.now());

                if (updated == 0) {
                    InventoryItem item = repository.findBySku(sku)
                        .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "SKU not found: " + sku));
                    String reason = "RESERVE".equals(operation)
                        ? "Insufficient stock for SKU " + sku + ": available=" + item.getAvailableQty()
                        : "Cannot release qty=" + quantity + " for SKU " + sku + ": reserved="
                            + item.getReservedQty();
                    throw new ResponseStatusException(HttpStatus.CONFLICT, reason);
                }

                InventoryItem item = repository.findBySku(sku)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "SKU not found: " + sku));
                LOG.info("Completed op={} qty={} sku={} key={} available={}",
                    operation, quantity, sku, idempotencyKey, item.getAvailableQty());
                return toResponse(item);
            });
        } catch (DataIntegrityViolationException ex) {
            // Concurrent request won the PK insert; return idempotent replay in a clean transaction.
            InventoryReservation committed = reservationRepository.findById(idempotencyKey)
                .orElseThrow(() -> ex);
            verifyIdempotentMatch(committed, sku, quantity, operation);
            LOG.info("Concurrent idempotent replay op={} key={} sku={}", operation, idempotencyKey, sku);
            return getBySku(sku);
        }
    }

    private String normalizeSku(String rawSku) {
        if (rawSku == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "SKU is required");
        }
        String normalized = rawSku.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("^[A-Z0-9-]{3,64}$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid SKU format");
        }
        return normalized;
    }

    private String validateAndTrimIdempotencyKey(String rawKey) {
        if (rawKey == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Valid Idempotency-Key header is required");
        }
        String trimmed = rawKey.trim();
        if (!SAFE_KEY.matcher(trimmed).matches()) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Idempotency-Key must be 1-128 chars matching [A-Za-z0-9._:-]"
            );
        }
        return trimmed;
    }

    private void verifyIdempotentMatch(InventoryReservation prev, String sku, int qty, String op) {
        if (!prev.getSku().equals(sku) || !prev.getQuantity().equals(qty) || !prev.getOperation().equals(op)) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Idempotency-Key reused with mismatched parameters"
            );
        }
    }

    private ItemResponse toResponse(InventoryItem item) {
        return new ItemResponse(
            item.getId(),
            item.getSku(),
            item.getName(),
            item.getAvailableQty(),
            item.getReservedQty(),
            item.getUnitPriceCents(),
            item.getUpdatedAt()
        );
    }
}
