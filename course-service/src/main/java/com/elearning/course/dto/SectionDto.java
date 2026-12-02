package com.elearning.course.dto;

import java.util.List;
import java.util.UUID;

public record SectionDto(UUID id, String title, int sortOrder, List<LessonDto> lessons) {
}
