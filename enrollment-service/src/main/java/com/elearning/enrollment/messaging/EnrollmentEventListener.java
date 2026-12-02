package com.elearning.enrollment.messaging;

import com.elearning.enrollment.dto.CourseUpdatedMessage;
import com.elearning.enrollment.dto.EnrollmentCreatedMessage;
import com.elearning.enrollment.dto.OrderEventMessage;
import com.elearning.enrollment.entity.Enrollment;
import com.elearning.enrollment.service.AccessCacheService;
import com.elearning.enrollment.service.EnrollmentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

@Component
public class EnrollmentEventListener {

    private static final Logger log = LoggerFactory.getLogger(EnrollmentEventListener.class);

    private final EnrollmentService enrollmentService;
    private final AccessCacheService accessCache;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final String enrollmentCreatedTopic;

    public EnrollmentEventListener(EnrollmentService enrollmentService, AccessCacheService accessCache,
                                   KafkaTemplate<String, String> kafka, ObjectMapper objectMapper,
                                   @Value("${app.kafka.topics.enrollment-created}") String enrollmentCreatedTopic) {
        this.enrollmentService = enrollmentService;
        this.accessCache = accessCache;
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.enrollmentCreatedTopic = enrollmentCreatedTopic;
    }

    @KafkaListener(topics = "${app.kafka.topics.order-paid}")
    public void onOrderPaid(String payload) {
        OrderEventMessage msg = objectMapper.readValue(payload, OrderEventMessage.class);
        log.info("Received order.paid {}", msg);
        Enrollment e = enrollmentService.enrollFromOrder(msg.eventId(), msg.userId(), msg.courseId(), msg.orderId());
        if (e == null) {
            return;
        }
        accessCache.put(e.getUserId(), e.getCourseId(), e.getId());
        EnrollmentCreatedMessage out = new EnrollmentCreatedMessage(UUID.randomUUID(), e.getId(), e.getUserId(),
                e.getCourseId(), Instant.now().toString());
        kafka.send(enrollmentCreatedTopic, e.getId().toString(), objectMapper.writeValueAsString(out));
    }

    @KafkaListener(topics = "${app.kafka.topics.course-updated}")
    public void onCourseUpdated(String payload) {
        CourseUpdatedMessage msg = objectMapper.readValue(payload, CourseUpdatedMessage.class);
        log.info("Received course.updated {}", msg);
        enrollmentService.handleCourseUpdated(msg.eventId(), msg.courseId(), (int) msg.totalLessons());
    }
}
