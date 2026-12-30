package buzz.practise.inventory.model;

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
@Table(name = "inventory_items")
public class InventoryItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String sku;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(name = "available_qty", nullable = false)
    private Integer availableQty;

    @Column(name = "reserved_qty", nullable = false)
    private Integer reservedQty = 0;

    @Column(name = "unit_price_cents", nullable = false)
    private Integer unitPriceCents;

    @Version
    private Long version = 0L;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public InventoryItem() {
    }

    public InventoryItem(String sku, String name, Integer availableQty, Integer unitPriceCents) {
        this.sku = sku;
        this.name = name;
        this.availableQty = availableQty;
        this.reservedQty = 0;
        this.unitPriceCents = unitPriceCents;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getSku() {
        return sku;
    }

    public String getName() {
        return name;
    }

    public Integer getAvailableQty() {
        return availableQty;
    }

    public Integer getReservedQty() {
        return reservedQty;
    }

    public Integer getUnitPriceCents() {
        return unitPriceCents;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
