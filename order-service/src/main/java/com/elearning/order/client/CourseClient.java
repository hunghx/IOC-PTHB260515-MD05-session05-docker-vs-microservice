package com.elearning.order.client;

import com.elearning.order.dto.CoursePricing;
import com.elearning.order.web.ApiException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.UUID;

@Component
public class CourseClient {

    private final RestClient restClient;

    public CourseClient(@Qualifier("loadBalancedRestClientBuilder") RestClient.Builder lbBuilder) {
        this.restClient = lbBuilder.baseUrl("http://COURSE-SERVICE").build();
    }

    public CoursePricing getPricing(UUID courseId) {
        try {
            return restClient.get()
                    .uri("/internal/courses/{id}/pricing", courseId)
                    .retrieve()
                    .onStatus(HttpStatusCode::is4xxClientError, (req, res) -> {
                        throw ApiException.notFound("Không tìm thấy khóa học " + courseId);
                    })
                    .body(CoursePricing.class);
        } catch (ApiException e) {
            throw e;
        } catch (RestClientException e) {
            throw ApiException.unavailable("course-service tạm thời không khả dụng: " + e.getMessage());
        }
    }
}
