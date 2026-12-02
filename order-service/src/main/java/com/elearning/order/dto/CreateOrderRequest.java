package com.elearning.order.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CreateOrderRequest(@NotNull UUID courseId, String idempotencyKey) {
}
