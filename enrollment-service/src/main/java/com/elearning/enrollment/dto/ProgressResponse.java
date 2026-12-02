package com.elearning.enrollment.dto;

import java.util.List;

public record ProgressResponse(EnrollmentDto enrollment, List<LessonProgressDto> lessons) {
}
