package com.elearning.order.dto;

import java.util.UUID;

public record OrderEventMessage(UUID eventId, UUID orderId, UUID userId, UUID courseId, String occurredAt) {
}
