package com.elearning.enrollment.web;

import com.elearning.enrollment.dto.*;
import com.elearning.enrollment.service.EnrollmentService;
import com.elearning.enrollment.service.ProgressService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Header X-User-Id do API Gateway/Auth truyền xuống (demo). */
@RestController
@RequestMapping("/api/v1")
public class EnrollmentController {

    private final EnrollmentService enrollmentService;
    private final ProgressService progressService;

    public EnrollmentController(EnrollmentService enrollmentService, ProgressService progressService) {
        this.enrollmentService = enrollmentService;
        this.progressService = progressService;
    }

    @GetMapping("/enrollments/me")
    public List<EnrollmentDto> mine(@RequestHeader("X-User-Id") UUID userId) {
        return enrollmentService.myEnrollments(userId);
    }

    @GetMapping("/enrollments/check")
    public AccessCheckResponse check(@RequestHeader("X-User-Id") UUID userId, @RequestParam UUID courseId) {
        return enrollmentService.check(userId, courseId);
    }

    @GetMapping("/enrollments/{courseId}/progress")
    public ProgressResponse progress(@RequestHeader("X-User-Id") UUID userId, @PathVariable UUID courseId) {
        return progressService.getProgress(userId, courseId);
    }

    @PostMapping("/progress/heartbeat")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void heartbeat(@RequestHeader("X-User-Id") UUID userId, @Valid @RequestBody HeartbeatRequest req) {
        progressService.heartbeat(userId, req);
    }

    @PostMapping("/progress/complete")
    public EnrollmentDto complete(@RequestHeader("X-User-Id") UUID userId,
                                  @Valid @RequestBody CompleteLessonRequest req) {
        return progressService.completeLesson(userId, req);
    }
}
