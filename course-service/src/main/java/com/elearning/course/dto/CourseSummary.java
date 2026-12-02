package com.elearning.course.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record CourseSummary(UUID id, String title, String slug, BigDecimal price, BigDecimal discountPrice,
                            boolean hasSeatLimit, Integer availableSeats, String status) {
}
