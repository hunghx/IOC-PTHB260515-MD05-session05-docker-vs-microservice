package com.elearning.order.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record OrderResponse(UUID id, String orderCode, UUID userId, UUID courseId, String courseTitle,
                            BigDecimal totalAmount, String currency, String status, boolean seatReserved,
                            LocalDateTime expiresAt, LocalDateTime createdAt, String paymentUrl) {
}
