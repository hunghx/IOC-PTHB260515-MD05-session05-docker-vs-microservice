package com.elearning.order.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Phản hồi từ course-service (/internal/courses/{id}/pricing). */
public record CoursePricing(UUID courseId, String title, BigDecimal price, BigDecimal effectivePrice,
                            boolean hasSeatLimit, Integer availableSeats, String status, long totalLessons) {
}
