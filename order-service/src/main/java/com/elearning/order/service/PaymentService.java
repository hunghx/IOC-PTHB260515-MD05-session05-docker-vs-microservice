package com.elearning.order.service;

import com.elearning.order.client.CourseClient;
import com.elearning.order.dto.CoursePricing;
import com.elearning.order.dto.PaymentWebhookRequest;
import com.elearning.order.entity.*;
import com.elearning.order.repository.OrderItemRepository;
import com.elearning.order.repository.OrderRepository;
import com.elearning.order.repository.PaymentTransactionRepository;
import com.elearning.order.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final OrderRepository orderRepository;
    private final OrderItemRepository itemRepository;
    private final PaymentTransactionRepository paymentRepository;
    private final SeatReservationService seatService;
    private final OutboxService outboxService;
    private final CourseClient courseClient;
    private final ObjectMapper objectMapper;
    private final String webhookSecret;
    private final String paidTopic;

    public PaymentService(OrderRepository orderRepository, OrderItemRepository itemRepository,
                          PaymentTransactionRepository paymentRepository, SeatReservationService seatService,
                          OutboxService outboxService, CourseClient courseClient, ObjectMapper objectMapper,
                          @Value("${app.payment.webhook-secret}") String webhookSecret,
                          @Value("${app.kafka.topics.order-paid}") String paidTopic) {
        this.orderRepository = orderRepository;
        this.itemRepository = itemRepository;
        this.paymentRepository = paymentRepository;
        this.seatService = seatService;
        this.outboxService = outboxService;
        this.courseClient = courseClient;
        this.objectMapper = objectMapper;
        this.webhookSecret = webhookSecret;
        this.paidTopic = paidTopic;
    }

    /**
     * Xử lý webhook thanh toán. Idempotent theo gatewayTxnId; khóa dòng đơn hàng (SELECT ... FOR UPDATE)
     * để serialize với job hết hạn.
     */
    @Transactional
    public String handleWebhook(String secret, PaymentWebhookRequest req) {
        if (secret == null || !MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8),
                webhookSecret.getBytes(StandardCharsets.UTF_8))) {
            throw ApiException.unauthorized("Webhook secret không hợp lệ");
        }
        if (paymentRepository.existsByGatewayTxnId(req.gatewayTxnId())) {
            return "DUPLICATE_IGNORED";
        }
        Order order = orderRepository.findByOrderCodeForUpdate(req.orderCode())
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy đơn " + req.orderCode()));
        OrderItem item = itemRepository.findByOrderId(order.getId()).get(0);
        boolean success = "SUCCESS".equalsIgnoreCase(req.status());

        if (success && req.amount() != null && req.amount().compareTo(order.getTotalAmount()) != 0) {
            throw ApiException.badRequest("Số tiền thanh toán không khớp đơn hàng");
        }

        PaymentTransaction txn = new PaymentTransaction();
        txn.setOrderId(order.getId());
        txn.setGateway(req.gateway() == null ? "MOCK" : req.gateway().toUpperCase());
        txn.setGatewayTxnId(req.gatewayTxnId());
        txn.setAmount(req.amount() == null ? order.getTotalAmount() : req.amount());
        txn.setStatus(success ? "SUCCESS" : "FAILED");
        txn.setRawWebhookPayload(objectMapper.writeValueAsString(req));
        paymentRepository.save(txn);

        if (!success) {
            log.info("Payment FAILED for order {}", order.getOrderCode());
            return "FAILED_RECORDED";
        }

        switch (order.getStatus()) {
            case PAID, REFUNDED -> {
                return "ALREADY_FINALIZED";
            }
            case PENDING -> {
                markPaid(order, item);
                return "PAID";
            }
            default -> {   // EXPIRED / CANCELLED: thanh toán muộn
                return handleLatePayment(order, item);
            }
        }
    }
    // Giai đoạn : Promting Engineering  => Context Engineering => Agent(Skills) Harness Engineering => Loop Engineering 

    private String handleLatePayment(Order order, OrderItem item) {
        CoursePricing course = courseClient.getPricing(item.getCourseId());
        if (course.hasSeatLimit()
                && !seatService.reserve(order.getId(), item.getCourseId(), order.getUserId(), course.availableSeats())) {
            order.setStatus(OrderStatus.REFUNDED);   // hết chỗ -> hoàn tiền (mô phỏng)
            orderRepository.save(order);
            log.warn("Late payment for order {} but course is full -> REFUNDED", order.getOrderCode());
            return "LATE_PAYMENT_REFUNDED";
        }
        markPaid(order, item);
        return "PAID_LATE";
    }

    private void markPaid(Order order, OrderItem item) {
        order.setStatus(OrderStatus.PAID);
        order.setSeatReserved(false);      // chỗ đã được bán, không hoàn nữa
        orderRepository.save(order);
        outboxService.add(paidTopic, order, item.getCourseId());
        seatService.confirm(order.getId());
        log.info("Order {} PAID", order.getOrderCode());
    }
}
