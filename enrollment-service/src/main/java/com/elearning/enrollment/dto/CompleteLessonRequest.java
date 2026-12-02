package com.elearning.enrollment.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CompleteLessonRequest(@NotNull UUID courseId, @NotNull UUID lessonId) {
}
