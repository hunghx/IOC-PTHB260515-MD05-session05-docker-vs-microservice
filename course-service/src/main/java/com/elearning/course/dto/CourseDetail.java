package com.elearning.course.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record CourseDetail(
        UUID id,
        UUID instructorId,
        UUID categoryId,
        String title,
        String slug,
        String description,
        BigDecimal price,
        BigDecimal discountPrice,
        BigDecimal effectivePrice,
        boolean hasSeatLimit,
        Integer maxSeats,
        Integer availableSeats,
        String status,
        long totalLessons,
        long totalDurationSec,
        List<SectionDto> sections) {

    /** availableSeats luôn lấy realtime từ Redis nên được ghi đè sau khi đọc cache. */
    public CourseDetail withAvailableSeats(Integer seats) {
        return new CourseDetail(id, instructorId, categoryId, title, slug, description, price, discountPrice,
                effectivePrice, hasSeatLimit, maxSeats, seats, status, totalLessons, totalDurationSec, sections);
    }
}
