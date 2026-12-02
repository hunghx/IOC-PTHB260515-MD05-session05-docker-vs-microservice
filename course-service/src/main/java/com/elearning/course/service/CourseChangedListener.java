package com.elearning.course.service;

import com.elearning.course.dto.CourseUpdatedMessage;
import com.elearning.course.repository.LessonRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

@Component
public class CourseChangedListener {

    private static final Logger log = LoggerFactory.getLogger(CourseChangedListener.class);

    private final CourseCacheService cache;
    private final LessonRepository lessonRepository;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final String courseUpdatedTopic;

    public CourseChangedListener(CourseCacheService cache, LessonRepository lessonRepository,
                                 KafkaTemplate<String, String> kafka, ObjectMapper objectMapper,
                                 @Value("${app.kafka.topics.course-updated}") String courseUpdatedTopic) {
        this.cache = cache;
        this.lessonRepository = lessonRepository;
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.courseUpdatedTopic = courseUpdatedTopic;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCourseChanged(CourseChangedEvent event) {
        cache.evictDetail(event.courseId());
        if (!event.notifyOthers()) {
            return;
        }
        long totalLessons = lessonRepository.countByCourseId(event.courseId());
        CourseUpdatedMessage msg = new CourseUpdatedMessage(UUID.randomUUID(), event.courseId(),
                totalLessons, Instant.now().toString());
        kafka.send(courseUpdatedTopic, event.courseId().toString(), objectMapper.writeValueAsString(msg));
        log.info("Published course.updated for course {} (totalLessons={})", event.courseId(), totalLessons);
    }
}
