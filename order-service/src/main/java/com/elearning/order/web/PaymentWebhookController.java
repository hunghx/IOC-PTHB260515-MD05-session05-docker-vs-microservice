package com.elearning.order.web;

import com.elearning.order.dto.PaymentWebhookRequest;
import com.elearning.order.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentWebhookController {

    private final PaymentService paymentService;

    public PaymentWebhookController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    /** Cổng thanh toán (hoặc Postman khi test) gọi vào đây. Xác thực bằng header X-Webhook-Secret. */
    @PostMapping("/webhook")
    public Map<String, String> webhook(@RequestHeader(value = "X-Webhook-Secret", required = false) String secret,
                                       @Valid @RequestBody PaymentWebhookRequest req) {
        return Map.of("result", paymentService.handleWebhook(secret, req));
    }
}
