package com.elearning.enrollment.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record EnrollmentDto(UUID id, UUID userId, UUID courseId, UUID orderId, String status,
                            BigDecimal progressPercent, LocalDateTime enrolledAt, LocalDateTime completedAt,
                            LocalDateTime lastAccessedAt) {
}
