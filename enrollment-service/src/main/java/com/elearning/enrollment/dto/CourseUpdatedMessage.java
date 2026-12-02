package com.elearning.enrollment.dto;

import java.util.UUID;

public record CourseUpdatedMessage(UUID eventId, UUID courseId, long totalLessons, String occurredAt) {
}
