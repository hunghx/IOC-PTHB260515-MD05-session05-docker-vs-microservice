package com.elearning.course.dto;

import java.util.UUID;

public record LessonDto(UUID id, String title, String type, String videoUrl,
                        int durationSec, boolean preview, int sortOrder) {
}
