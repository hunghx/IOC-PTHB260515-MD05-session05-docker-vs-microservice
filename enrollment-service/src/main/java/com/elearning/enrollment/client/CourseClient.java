package com.elearning.enrollment.client;

import com.elearning.enrollment.dto.CourseInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Optional;
import java.util.UUID;

@Component
public class CourseClient {

    private static final Logger log = LoggerFactory.getLogger(CourseClient.class);

    private final RestClient restClient;

    public CourseClient(@Qualifier("loadBalancedRestClientBuilder") RestClient.Builder lbBuilder) {
        this.restClient = lbBuilder.baseUrl("http://COURSE-SERVICE").build();
    }

    /** Lỗi gọi course-service không làm hỏng luồng ghi danh: trả Optional.empty(). */
    public Optional<CourseInfo> getCourse(UUID courseId) {
        try {
            return Optional.ofNullable(restClient.get()
                    .uri("/internal/courses/{id}/pricing", courseId)
                    .retrieve()
                    .body(CourseInfo.class));
        } catch (Exception e) {
            log.warn("Cannot fetch course {} from course-service: {}", courseId, e.getMessage());
            return Optional.empty();
        }
    }
}
