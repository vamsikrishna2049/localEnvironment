package buzz.practise.order.service;
import java.time.Instant;
import buzz.practise.order.client.InventoryClient;
import buzz.practise.order.dto.OrderDtos.CreateOrderRequest;
import buzz.practise.order.dto.OrderDtos.InventoryItemView;
import buzz.practise.order.dto.OrderDtos.OrderResponse;
import buzz.practise.order.model.CustomerOrder;
import buzz.practise.order.repository.OrderRepository;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {

    private static final Logger LOG = LoggerFactory.getLogger(OrderService.class);
    // Max 117 chars leaves headroom for "compensate-" (11 chars) within VARCHAR(128) idempotency columns.
    private static final Pattern SAFE_IDEM_KEY = Pattern.compile("^[A-Za-z0-9._:-]{1,117}$");
    private static final int MAX_OWNER_LENGTH = 160;
    private static final int MAX_PAGE_SIZE = 100;

    private final OrderRepository repository;
    private final InventoryClient inventoryClient;
    private final TransactionTemplate transactionTemplate;

    public OrderService(
        OrderRepository repository,
        InventoryClient inventoryClient,
        TransactionTemplate transactionTemplate
    ) {
        this.repository = repository;
        this.inventoryClient = inventoryClient;
        this.transactionTemplate = transactionTemplate;
    }

    @Transactional(readOnly = true)
    public Page<OrderResponse> listForUser(Authentication auth, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by("id").descending());
        Page<CustomerOrder> orders = isAdmin(auth)
            ? repository.findAll(pageable)
            : repository.findByOwnerSubject(auth.getName(), pageable);
        return orders.map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public OrderResponse getById(Long id, Authentication auth) {
        CustomerOrder order = repository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found: " + id));
        enforceOwnershipOrAdmin(order, auth);
        return toResponse(order);
    }

    public OrderResponse createOrder(
        CreateOrderRequest request,
        String bearerHeader,
        String rawIdempotencyKey,
        Authentication auth
    ) {
        String ownerSubject = auth.getName();
        if (ownerSubject == null || ownerSubject.isBlank() || ownerSubject.length() > MAX_OWNER_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid authenticated subject");
        }

        String idemKey = resolveIdempotencyKey(rawIdempotencyKey);
        String sku = request.sku().trim().toUpperCase(Locale.ROOT);
        String customerEmail = request.customerEmail().trim();

        Optional<CustomerOrder> existing = repository.findByIdempotencyKey(idemKey);
        if (existing.isPresent()) {
            verifyReplayMatch(existing.get(), sku, request.quantity(), customerEmail, auth);
            return toResponse(existing.get());
        }

        InventoryItemView reserved = inventoryClient.reserveStock(
            sku, request.quantity(), bearerHeader, "reserve-" + idemKey
        );
        if (reserved == null || reserved.unitPriceCents() == null) {
            LOG.error("Inventory service returned missing unit price after reserve; compensating sku={}", sku);
            compensateReserve(sku, request.quantity(), bearerHeader, idemKey);
            throw new ResponseStatusException(
                HttpStatus.BAD_GATEWAY,
                "Inventory service returned invalid item pricing"
            );
        }

        long total = Math.multiplyExact(reserved.unitPriceCents().longValue(), request.quantity().longValue());

        try {
            CustomerOrder saved = repository.saveAndFlush(new CustomerOrder(
                ownerSubject,
                idemKey,
                customerEmail,
                sku,
                request.quantity(),
                total,
                "CONFIRMED"
            ));
            LOG.info("Created order id={} sku={} qty={} totalCents={}",
                saved.getId(), sku, request.quantity(), total);
            return toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            // Re-check before compensating so a concurrent duplicate request never releases a confirmed order's stock.
            Optional<CustomerOrder> committed = repository.findByIdempotencyKey(idemKey);
            if (committed.isPresent()) {
                verifyReplayMatch(committed.get(), sku, request.quantity(), customerEmail, auth);
                LOG.info("Concurrent idempotent replay returned order id={} sku={}", committed.get().getId(), sku);
                return toResponse(committed.get());
            }
            LOG.error("Order persistence failed with integrity error and no committed row; compensating sku={}",
                sku, ex);
            compensateReserve(sku, request.quantity(), bearerHeader, idemKey);
            throw ex;
        } catch (RuntimeException ex) {
            LOG.error("Order persistence failed after inventory reserve; invoking compensation sku={}", sku, ex);
            compensateReserve(sku, request.quantity(), bearerHeader, idemKey);
            throw ex;
        }
    }

    public OrderResponse cancelOrder(Long id, String bearerHeader, Authentication auth) {
        // Step 1: Short committed DB transaction to lock status before releasing downstream stock.
        CustomerOrder locked = transactionTemplate.execute(status -> {
            CustomerOrder order = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found: " + id));
            enforceOwnershipOrAdmin(order, auth);

            if ("CANCELLED".equals(order.getStatus())) {
                return order;
            }

     int updated = repository.transitionStatus(id,"CONFIRMED","CANCELLING",Instant.now());
            if (updated == 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Order cancellation already in progress");
            }
            return order;
        });

        if (locked == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to load order state");
        }
        if ("CANCELLED".equals(locked.getStatus())) {
            return toResponse(locked);
        }

        // Step 2: Invoke remote inventory release outside any DB transaction to avoid holding connections/locks.
        try {
            inventoryClient.releaseStock(locked.getSku(), locked.getQuantity(), bearerHeader, "cancel-" + id);
        } catch (RuntimeException ex) {
            try {
                transactionTemplate.executeWithoutResult(
status -> repository.transitionStatus(    id,     "CANCELLING",     "CONFIRMED",    Instant.now())
                );
            } catch (RuntimeException revertEx) {
                LOG.error("CRITICAL: Failed to revert order id={} from CANCELLING to CONFIRMED", id, revertEx);
            }
            throw ex;
        }

        // Step 3: Short committed DB transaction to finalize CANCELLED status.
        try {
            CustomerOrder finalized = transactionTemplate.execute(status -> {
int done = repository.transitionStatus(id,     "CANCELLING",     "CANCELLED",    Instant.now());
                if (done == 0) {
                    throw new IllegalStateException("Order id=" + id + " was no longer in CANCELLING state");
                }
                return repository.findById(id).orElseThrow();
            });
            LOG.info("Cancelled order id={} sku={}", id, finalized.getSku());
            return toResponse(finalized);
        } catch (RuntimeException ex) {
            LOG.error("CRITICAL: Stock released but final CANCELLED update failed for order id={} sku={}",
                id, locked.getSku(), ex);
            throw ex;
        }
    }

    private void compensateReserve(String sku, int quantity, String bearerHeader, String idemKey) {
        try {
            inventoryClient.releaseStock(sku, quantity, bearerHeader, "compensate-" + idemKey);
        } catch (RuntimeException compEx) {
            LOG.error("CRITICAL: Compensation release failed for sku={}", sku, compEx);
        }
    }

    private String resolveIdempotencyKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return UUID.randomUUID().toString();
        }
        String trimmed = rawKey.trim();
        if (!SAFE_IDEM_KEY.matcher(trimmed).matches()) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Idempotency-Key must be 1-117 chars matching [A-Za-z0-9._:-]"
            );
        }
        return trimmed;
    }

    private void verifyReplayMatch(
        CustomerOrder existing,
        String sku,
        int quantity,
        String customerEmail,
        Authentication auth
    ) {
        enforceOwnershipOrAdmin(existing, auth);
        if (!existing.getSku().equals(sku)
            || !existing.getQuantity().equals(quantity)
            || !existing.getCustomerEmail().equalsIgnoreCase(customerEmail)) {
            throw new ResponseStatusException(
                HttpStatus.CONFLICT,
                "Idempotency-Key reused with mismatched order parameters"
            );
        }
    }

    private boolean isAdmin(Authentication auth) {
        return auth.getAuthorities().stream()
            .anyMatch(a -> "ROLE_INVENTORY_ADMIN".equals(a.getAuthority()));
    }

    private void enforceOwnershipOrAdmin(CustomerOrder order, Authentication auth) {
        if (!isAdmin(auth) && !order.getOwnerSubject().equals(auth.getName())) {
            throw new AccessDeniedException("Not authorized to access this order");
        }
    }

    private OrderResponse toResponse(CustomerOrder order) {
        return new OrderResponse(
            order.getId(),
            order.getOwnerSubject(),
            order.getCustomerEmail(),
            order.getSku(),
            order.getQuantity(),
            order.getTotalPriceCents(),
            order.getStatus(),
            order.getCreatedAt()
        );
    }
}
