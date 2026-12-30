package buzz.practise.order.repository;

import buzz.practise.order.model.CustomerOrder;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<CustomerOrder, Long> {

    Page<CustomerOrder> findByOwnerSubject(String ownerSubject, Pageable pageable);

    Optional<CustomerOrder> findByIdempotencyKey(String idempotencyKey);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        UPDATE CustomerOrder o
        SET o.status = :nextStatus,
            o.version = o.version + 1,
            o.updatedAt = :updatedAt
        WHERE o.id = :id
          AND o.status = :expectedStatus
        """)
    int transitionStatus(
        @Param("id") Long id,
        @Param("expectedStatus") String expectedStatus,
        @Param("nextStatus") String nextStatus,
        @Param("updatedAt") Instant updatedAt
    );
}
