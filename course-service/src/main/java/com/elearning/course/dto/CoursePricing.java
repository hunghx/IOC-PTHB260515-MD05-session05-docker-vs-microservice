package com.elearning.course.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Dữ liệu nội bộ cho order-service / enrollment-service. */
public record CoursePricing(UUID courseId, String title, BigDecimal price, BigDecimal effectivePrice,
                            boolean hasSeatLimit, Integer availableSeats, String status, long totalLessons) {
}
