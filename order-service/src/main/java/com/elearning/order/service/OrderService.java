package com.elearning.order.service;

import com.elearning.order.client.CourseClient;
import com.elearning.order.dto.CoursePricing;
import com.elearning.order.dto.CreateOrderRequest;
import com.elearning.order.dto.OrderResponse;
import com.elearning.order.entity.*;
import com.elearning.order.repository.OrderItemRepository;
import com.elearning.order.repository.OrderRepository;
import com.elearning.order.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orderRepository;
    private final OrderItemRepository itemRepository;
    private final CourseClient courseClient;
    private final SeatReservationService seatService;
    private final OutboxService outboxService;
    private final TransactionTemplate tx;
    private final long holdMinutes;
    private final String checkoutBaseUrl;
    private final String expiredTopic;

    public OrderService(OrderRepository orderRepository, OrderItemRepository itemRepository,
                        CourseClient courseClient, SeatReservationService seatService,
                        OutboxService outboxService, PlatformTransactionManager txManager,
                        @Value("${app.order.hold-minutes}") long holdMinutes,
                        @Value("${app.payment.checkout-base-url}") String checkoutBaseUrl,
                        @Value("${app.kafka.topics.order-expired}") String expiredTopic) {
        this.orderRepository = orderRepository;
        this.itemRepository = itemRepository;
        this.courseClient = courseClient;
        this.seatService = seatService;
        this.outboxService = outboxService;
        this.tx = new TransactionTemplate(txManager);
        this.holdMinutes = holdMinutes;
        this.checkoutBaseUrl = checkoutBaseUrl;
        this.expiredTopic = expiredTopic;
    }

    /**
     * Tạo đơn: (1) idempotency -> (2) lấy giá từ course-service -> (3) giữ chỗ Redis (nếu có giới hạn)
     * -> (4) lưu đơn PENDING. Nếu bước 4 lỗi thì hoàn chỗ.
     */
    public OrderResponse create(UUID userId, CreateOrderRequest req) {
        String idemKey = req.idempotencyKey() != null && !req.idempotencyKey().isBlank()
                ? req.idempotencyKey() : UUID.randomUUID().toString();

        Optional<Order> existing = orderRepository.findByIdempotencyKey(idemKey);
        if (existing.isPresent()) {
            return toResponse(existing.get(), itemRepository.findByOrderId(existing.get().getId()).get(0));
        }

        CoursePricing course = courseClient.getPricing(req.courseId());
        if (!"PUBLISHED".equals(course.status())) {
            throw ApiException.badRequest("Khóa học chưa được xuất bản");
        }
        if (orderRepository.existsActive(userId, req.courseId(), List.of(OrderStatus.PENDING, OrderStatus.PAID))) {
            throw ApiException.conflict("Bạn đã mua hoặc đang có đơn chờ thanh toán cho khóa học này");
        }

        UUID orderId = UUID.randomUUID();
        boolean reserved = false;
        if (course.hasSeatLimit()) {
            if (!seatService.reserve(orderId, req.courseId(), userId, course.availableSeats())) {
                throw ApiException.conflict("Khóa học đã hết chỗ");
            }
            reserved = true;
        }

        try {
            final boolean seatReserved = reserved;
            return tx.execute(status -> {
                Order o = new Order();
                o.setId(orderId);
                o.setOrderCode(generateOrderCode());
                o.setUserId(userId);
                o.setTotalAmount(course.effectivePrice());
                o.setStatus(OrderStatus.PENDING);
                o.setSeatReserved(seatReserved);
                o.setIdempotencyKey(idemKey);
                o.setExpiresAt(LocalDateTime.now().plusMinutes(holdMinutes));
                orderRepository.save(o);

                OrderItem item = new OrderItem();
                item.setOrderId(orderId);
                item.setCourseId(course.courseId());
                item.setCourseTitleSnapshot(course.title());
                item.setPriceSnapshot(course.effectivePrice());
                itemRepository.save(item);
                return toResponse(o, item);
            });
        } catch (RuntimeException e) {
            if (reserved) {
                seatService.release(orderId, req.courseId());
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public OrderResponse get(UUID orderId, UUID userId) {
        Order o = orderRepository.findById(orderId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn hàng " + orderId));
        if (!o.getUserId().equals(userId)) {
            throw ApiException.forbidden("Đơn hàng không thuộc về bạn");
        }
        return toResponse(o, itemRepository.findByOrderId(orderId).get(0));
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> listMine(UUID userId, int page, int size) {
        List<Order> orders = orderRepository.findByUserIdOrderByCreatedAtDesc(userId,
                PageRequest.of(page, Math.min(size, 100)));
        Map<UUID, OrderItem> items = itemRepository
                .findByOrderIdIn(orders.stream().map(Order::getId).toList()).stream()
                .collect(Collectors.toMap(OrderItem::getOrderId, Function.identity(), (a, b) -> a));
        return orders.stream().map(o -> toResponse(o, items.get(o.getId()))).toList();
    }

    /** Người dùng chủ động hủy đơn đang chờ thanh toán -> nhả chỗ ngay. */
    @Transactional
    public OrderResponse cancel(UUID orderId, UUID userId) {
        Order o = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn hàng " + orderId));
        if (!o.getUserId().equals(userId)) {
            throw ApiException.forbidden("Đơn hàng không thuộc về bạn");
        }
        if (o.getStatus() != OrderStatus.PENDING) {
            throw ApiException.conflict("Chỉ hủy được đơn đang PENDING (hiện tại: " + o.getStatus() + ")");
        }
        OrderItem item = itemRepository.findByOrderId(orderId).get(0);
        o.setStatus(OrderStatus.CANCELLED);
        releaseSeatIfHeld(o, item.getCourseId());
        orderRepository.save(o);
        outboxService.add(expiredTopic, o, item.getCourseId());
        log.info("Order {} cancelled by user", o.getOrderCode());
        return toResponse(o, item);
    }

    /** Hoàn chỗ nếu đơn còn giữ chỗ (guard bởi cờ seat_reserved trong DB, chống hoàn trùng). */
    void releaseSeatIfHeld(Order o, UUID courseId) {
        if (o.isSeatReserved()) {
            seatService.release(o.getId(), courseId);
            o.setSeatReserved(false);
        }
    }

    OrderResponse toResponse(Order o, OrderItem item) {
        String paymentUrl = o.getStatus() == OrderStatus.PENDING
                ? checkoutBaseUrl + "?orderCode=" + o.getOrderCode() : null;
        return new OrderResponse(o.getId(), o.getOrderCode(), o.getUserId(),
                item == null ? null : item.getCourseId(), item == null ? null : item.getCourseTitleSnapshot(),
                o.getTotalAmount(), o.getCurrency(), o.getStatus().name(), o.isSeatReserved(),
                o.getExpiresAt(), o.getCreatedAt(), paymentUrl);
    }

    private String generateOrderCode() {
        return "ORD-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + "-"
                + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
    }
}
