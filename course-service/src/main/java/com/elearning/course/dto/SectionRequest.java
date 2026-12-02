package com.elearning.course.dto;

import jakarta.validation.constraints.NotBlank;

public record SectionRequest(@NotBlank String title, int sortOrder) {
}
