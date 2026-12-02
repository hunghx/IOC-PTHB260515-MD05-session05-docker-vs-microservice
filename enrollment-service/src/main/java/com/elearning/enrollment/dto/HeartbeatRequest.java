package com.elearning.enrollment.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.util.UUID;

public record HeartbeatRequest(@NotNull UUID courseId, @NotNull UUID lessonId, @PositiveOrZero int watchedSec) {
}
