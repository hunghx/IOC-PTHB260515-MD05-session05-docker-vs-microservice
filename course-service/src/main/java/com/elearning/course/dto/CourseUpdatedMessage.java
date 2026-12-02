package com.elearning.course.dto;

import java.util.UUID;

public record CourseUpdatedMessage(UUID eventId, UUID courseId, long totalLessons, String occurredAt) {
}
