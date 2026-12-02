package com.elearning.order.service;

import com.elearning.order.dto.OrderEventMessage;
import com.elearning.order.entity.Order;
import com.elearning.order.entity.OutboxEvent;
import com.elearning.order.repository.OutboxEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

/** Ghi sự kiện vào bảng outbox CÙNG transaction với thay đổi đơn hàng. */
@Service
public class OutboxService {

    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public OutboxService(OutboxEventRepository outboxRepository, ObjectMapper objectMapper) {
        this.outboxRepository = outboxRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void add(String topic, Order order, UUID courseId) {
        UUID eventId = UUID.randomUUID();
        OrderEventMessage msg = new OrderEventMessage(eventId, order.getId(), order.getUserId(), courseId,
                Instant.now().toString());
        OutboxEvent e = new OutboxEvent();
        e.setId(eventId);
        e.setAggregateType("Order");
        e.setAggregateId(order.getId());
        e.setTopic(topic);
        e.setPayload(objectMapper.writeValueAsString(msg));
        outboxRepository.save(e);
    }
}
