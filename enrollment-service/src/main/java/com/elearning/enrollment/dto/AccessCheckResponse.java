package com.elearning.enrollment.dto;

import java.util.UUID;

public record AccessCheckResponse(boolean enrolled, UUID enrollmentId) {
}
