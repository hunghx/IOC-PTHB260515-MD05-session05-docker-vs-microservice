package com.elearning.course.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;

public record LessonRequest(
        @NotBlank String title,
        String type,
        String videoUrl,
        @PositiveOrZero int durationSec,
        boolean preview,
        int sortOrder) {
}
