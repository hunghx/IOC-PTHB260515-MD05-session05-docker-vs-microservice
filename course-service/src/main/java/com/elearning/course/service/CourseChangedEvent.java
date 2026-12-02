package com.elearning.course.service;

import java.util.UUID;

/** Sự kiện nội bộ, được xử lý sau khi transaction commit (evict cache + Kafka course.updated). */
public record CourseChangedEvent(UUID courseId, boolean notifyOthers) {
}
