package buzz.practise.inventory.repository;

import buzz.practise.inventory.model.InventoryItem;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryRepository extends JpaRepository<InventoryItem, Long> {

    Optional<InventoryItem> findBySku(String sku);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE InventoryItem i "
        + "SET i.availableQty = i.availableQty - :qty, "
        + "    i.reservedQty = i.reservedQty + :qty, "
        + "    i.version = i.version + 1, "
        + "    i.updatedAt = :updatedAt "
        + "WHERE i.sku = :sku AND i.availableQty >= :qty")
    int atomicReserve(
        @Param("sku") String sku,
        @Param("qty") int qty,
        @Param("updatedAt") Instant updatedAt
    );

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE InventoryItem i "
        + "SET i.reservedQty = i.reservedQty - :qty, "
        + "    i.availableQty = i.availableQty + :qty, "
        + "    i.version = i.version + 1, "
        + "    i.updatedAt = :updatedAt "
        + "WHERE i.sku = :sku AND i.reservedQty >= :qty")
    int atomicRelease(
        @Param("sku") String sku,
        @Param("qty") int qty,
        @Param("updatedAt") Instant updatedAt
    );
}
