package com.elearning.order.dto;

import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;

/** Payload webhook từ cổng thanh toán (mock VNPay/Momo/Stripe). */
public record PaymentWebhookRequest(@NotBlank String orderCode, @NotBlank String gatewayTxnId,
                                    @NotBlank String status, BigDecimal amount, String gateway) {
}
