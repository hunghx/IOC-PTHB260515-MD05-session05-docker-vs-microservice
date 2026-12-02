package com.elearning.course.messaging;

import com.elearning.course.dto.OrderEventMessage;
import com.elearning.course.service.CourseService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class OrderEventListener {

    private static final Logger log = LoggerFactory.getLogger(OrderEventListener.class);

    private final CourseService courseService;
    private final ObjectMapper objectMapper;

    public OrderEventListener(CourseService courseService, ObjectMapper objectMapper) {
        this.courseService = courseService;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${app.kafka.topics.order-paid}")
    public void onOrderPaid(String payload) {
        OrderEventMessage msg = objectMapper.readValue(payload, OrderEventMessage.class);
        log.info("Received order.paid {}", msg);
        courseService.handleOrderPaid(msg.eventId(), msg.courseId());
    }

    @KafkaListener(topics = "${app.kafka.topics.order-expired}")
    public void onOrderExpired(String payload) {
        OrderEventMessage msg = objectMapper.readValue(payload, OrderEventMessage.class);
        log.info("Received order.expired {}", msg);
        courseService.handleOrderExpired(msg.eventId(), msg.courseId());
    }
}
