package com.elearning.enrollment.web;

import com.elearning.enrollment.dto.AccessCheckResponse;
import com.elearning.enrollment.service.EnrollmentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** API nội bộ: service khác (qua Eureka) kiểm tra quyền truy cập khóa học. */
@RestController
@RequestMapping("/internal/enrollments")
public class InternalEnrollmentController {

    private final EnrollmentService enrollmentService;

    public InternalEnrollmentController(EnrollmentService enrollmentService) {
        this.enrollmentService = enrollmentService;
    }

    @GetMapping("/check")
    public AccessCheckResponse check(@RequestParam UUID userId, @RequestParam UUID courseId) {
        return enrollmentService.check(userId, courseId);
    }
}
