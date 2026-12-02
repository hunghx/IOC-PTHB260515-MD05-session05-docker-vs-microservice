package com.elearning.order.repository;

import com.elearning.order.entity.Order;
import com.elearning.order.entity.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    Optional<Order> findByIdempotencyKey(String key);

    List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.orderCode = :code")
    Optional<Order> findByOrderCodeForUpdate(@Param("code") String code);

    @Query("select o.id from Order o where o.status = :status and o.expiresAt < :now order by o.expiresAt")
    List<UUID> findExpiredIds(@Param("status") OrderStatus status, @Param("now") LocalDateTime now, Pageable pageable);

    @Query("""
            select count(o) > 0 from Order o, OrderItem i
            where i.orderId = o.id and o.userId = :userId and i.courseId = :courseId and o.status in :statuses
            """)
    boolean existsActive(@Param("userId") UUID userId, @Param("courseId") UUID courseId,
                         @Param("statuses") Collection<OrderStatus> statuses);
}
