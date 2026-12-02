package com.elearning.order.web;

import com.elearning.order.dto.CreateOrderRequest;
import com.elearning.order.dto.OrderResponse;
import com.elearning.order.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse create(@RequestHeader("X-User-Id") UUID userId,
                                @RequestHeader(value = "Idempotency-Key", required = false) String idemHeader,
                                @Valid @RequestBody CreateOrderRequest req) {
        String key = req.idempotencyKey() != null ? req.idempotencyKey() : idemHeader;
        return orderService.create(userId, new CreateOrderRequest(req.courseId(), key));
    }

    @GetMapping
    public List<OrderResponse> mine(@RequestHeader("X-User-Id") UUID userId,
                                    @RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "10") int size) {
        return orderService.listMine(userId, page, size);
    }

    @GetMapping("/{id}")
    public OrderResponse get(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID userId) {
        return orderService.get(id, userId);
    }

    @PostMapping("/{id}/cancel")
    public OrderResponse cancel(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID userId) {
        return orderService.cancel(id, userId);
    }
}
