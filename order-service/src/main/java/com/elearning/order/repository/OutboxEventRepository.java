package com.elearning.order.repository;

import com.elearning.order.entity.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    /** SKIP LOCKED: nhiều instance order-service có thể relay song song mà không gửi trùng. */
    @Query(value = """
            select * from outbox_events where status = 'PENDING'
            order by created_at limit 50 for update skip locked
            """, nativeQuery = true)
    List<OutboxEvent> lockPendingBatch();
}
