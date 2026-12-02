package com.elearning.course.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.math.BigDecimal;
import java.util.UUID;

public record CourseRequest(
        @NotBlank String title,
        @NotBlank String slug,
        String description,
        @NotNull @PositiveOrZero BigDecimal price,
        @PositiveOrZero BigDecimal discountPrice,
        UUID categoryId,
        boolean hasSeatLimit,
        Integer maxSeats) {
}
