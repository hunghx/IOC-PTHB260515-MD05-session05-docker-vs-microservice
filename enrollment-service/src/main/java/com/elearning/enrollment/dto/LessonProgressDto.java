package com.elearning.enrollment.dto;

import java.util.UUID;

public record LessonProgressDto(UUID lessonId, int lastWatchedSec, boolean completed) {
}
