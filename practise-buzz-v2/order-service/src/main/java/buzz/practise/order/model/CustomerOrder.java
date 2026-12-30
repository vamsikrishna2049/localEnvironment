package buzz.practise.order.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

@Entity
@Table(name = "customer_orders")
public class CustomerOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_subject", nullable = false, length = 160)
    private String ownerSubject;

    @Column(name = "idempotency_key", unique = true, length = 128)
    private String idempotencyKey;

    @Column(name = "customer_email", nullable = false, length = 160)
    private String customerEmail;

    @Column(nullable = false, length = 64)
    private String sku;

    @Column(nullable = false)
    private Integer quantity;

    @Column(name = "total_price_cents", nullable = false)
    private Long totalPriceCents;

    @Column(nullable = false, length = 32)
    private String status;

    @Version
    private Long version = 0L;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public CustomerOrder() {
    }

    public CustomerOrder(
        String ownerSubject,
        String idempotencyKey,
        String customerEmail,
        String sku,
        Integer quantity,
        Long totalPriceCents,
        String status
    ) {
        this.ownerSubject = ownerSubject;
        this.idempotencyKey = idempotencyKey;
        this.customerEmail = customerEmail;
        this.sku = sku;
        this.quantity = quantity;
        this.totalPriceCents = totalPriceCents;
        this.status = status;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getOwnerSubject() {
        return ownerSubject;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getCustomerEmail() {
        return customerEmail;
    }

    public String getSku() {
        return sku;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public Long getTotalPriceCents() {
        return totalPriceCents;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
