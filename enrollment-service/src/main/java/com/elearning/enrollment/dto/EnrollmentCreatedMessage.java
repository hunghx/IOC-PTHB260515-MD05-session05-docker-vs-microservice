package com.elearning.enrollment.dto;

import java.util.UUID;

public record EnrollmentCreatedMessage(UUID eventId, UUID enrollmentId, UUID userId, UUID courseId,
                                       String occurredAt) {
}
