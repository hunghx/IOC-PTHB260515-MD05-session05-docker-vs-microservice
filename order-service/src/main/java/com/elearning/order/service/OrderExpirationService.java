package com.elearning.order.service;

import com.elearning.order.entity.Order;
import com.elearning.order.entity.OrderItem;
import com.elearning.order.entity.OrderStatus;
import com.elearning.order.repository.OrderItemRepository;
import com.elearning.order.repository.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Job hủy đơn PENDING quá hạn, nhả chỗ trên Redis và phát order.expired. */
@Service
public class OrderExpirationService {

    private static final Logger log = LoggerFactory.getLogger(OrderExpirationService.class);

    private final OrderRepository orderRepository;
    private final OrderItemRepository itemRepository;
    private final SeatReservationService seatService;
    private final OutboxService outboxService;
    private final OrderExpirationService self;
    private final String expiredTopic;

    public OrderExpirationService(OrderRepository orderRepository, OrderItemRepository itemRepository,
                                  SeatReservationService seatService, OutboxService outboxService,
                                  @org.springframework.context.annotation.Lazy OrderExpirationService self,
                                  @Value("${app.kafka.topics.order-expired}") String expiredTopic) {
        this.orderRepository = orderRepository;
        this.itemRepository = itemRepository;
        this.seatService = seatService;
        this.outboxService = outboxService;
        this.self = self;
        this.expiredTopic = expiredTopic;
    }

    @Scheduled(fixedDelayString = "${app.order.expiration-scan-ms}")
    public void scan() {
        List<UUID> ids = orderRepository.findExpiredIds(OrderStatus.PENDING, LocalDateTime.now(),
                PageRequest.of(0, 100));
        for (UUID id : ids) {
            try {
                self.expireOne(id);
            } catch (Exception e) {
                log.error("Failed to expire order {}: {}", id, e.getMessage());
            }
        }
    }

    /** Mỗi đơn một transaction; khóa dòng và kiểm tra lại trạng thái để tránh race với webhook. */
    @Transactional
    public void expireOne(UUID orderId) {
        Order o = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (o == null || o.getStatus() != OrderStatus.PENDING || o.getExpiresAt().isAfter(LocalDateTime.now())) {
            return;
        }
        OrderItem item = itemRepository.findByOrderId(orderId).get(0);
        o.setStatus(OrderStatus.EXPIRED);
        if (o.isSeatReserved()) {
            seatService.release(orderId, item.getCourseId());
            o.setSeatReserved(false);
        }
        orderRepository.save(o);
        outboxService.add(expiredTopic, o, item.getCourseId());
        log.info("Order {} expired, seat released", o.getOrderCode());
    }
}
