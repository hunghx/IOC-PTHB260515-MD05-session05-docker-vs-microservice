package com.elearning.order.service;

import com.elearning.order.entity.OutboxEvent;
import com.elearning.order.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Outbox Relay: đọc PENDING -> publish Kafka (at-least-once) -> đánh dấu PUBLISHED. */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository outboxRepository;
    private final KafkaTemplate<String, String> kafka;

    public OutboxRelay(OutboxEventRepository outboxRepository, KafkaTemplate<String, String> kafka) {
        this.outboxRepository = outboxRepository;
        this.kafka = kafka;
    }

    @Scheduled(fixedDelayString = "${app.order.outbox-poll-ms}")
    @Transactional
    public void relay() {
        List<OutboxEvent> batch = outboxRepository.lockPendingBatch();
        for (OutboxEvent e : batch) {
            try {
                kafka.send(e.getTopic(), e.getAggregateId().toString(), e.getPayload()).get(5, TimeUnit.SECONDS);
                e.setStatus("PUBLISHED");
                e.setPublishedAt(LocalDateTime.now());
                log.info("Outbox published {} -> {}", e.getId(), e.getTopic());
            } catch (Exception ex) {
                log.warn("Outbox publish failed for {} ({}), will retry", e.getId(), ex.getMessage());
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                break; // giữ thứ tự, thử lại ở lần quét sau
            }
        }
    }
}
