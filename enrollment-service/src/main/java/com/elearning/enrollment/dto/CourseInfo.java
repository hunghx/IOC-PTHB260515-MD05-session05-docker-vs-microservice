package com.elearning.enrollment.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Phản hồi từ course-service (/internal/courses/{id}/pricing) - chỉ dùng totalLessons. */
public record CourseInfo(UUID courseId, String title, BigDecimal price, BigDecimal effectivePrice,
                         boolean hasSeatLimit, Integer availableSeats, String status, long totalLessons) {
}
