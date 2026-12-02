package com.elearning.enrollment.service;

import com.elearning.enrollment.client.CourseClient;
import com.elearning.enrollment.dto.*;
import com.elearning.enrollment.entity.CourseStats;
import com.elearning.enrollment.entity.Enrollment;
import com.elearning.enrollment.entity.ProcessedEvent;
import com.elearning.enrollment.repository.CourseStatsRepository;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.enrollment.repository.LessonProgressRepository;
import com.elearning.enrollment.repository.ProcessedEventRepository;
import com.elearning.enrollment.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class EnrollmentService {

    private static final Logger log = LoggerFactory.getLogger(EnrollmentService.class);

    private final EnrollmentRepository enrollmentRepository;
    private final LessonProgressRepository progressRepository;
    private final CourseStatsRepository statsRepository;
    private final ProcessedEventRepository processedEventRepository;
    private final CourseClient courseClient;
    private final AccessCacheService accessCache;

    public EnrollmentService(EnrollmentRepository enrollmentRepository, LessonProgressRepository progressRepository,
                             CourseStatsRepository statsRepository, ProcessedEventRepository processedEventRepository,
                             CourseClient courseClient, AccessCacheService accessCache) {
        this.enrollmentRepository = enrollmentRepository;
        this.progressRepository = progressRepository;
        this.statsRepository = statsRepository;
        this.processedEventRepository = processedEventRepository;
        this.courseClient = courseClient;
        this.accessCache = accessCache;
    }

    /**
     * Ghi danh từ sự kiện order.paid. Idempotent (processed_events + unique user/course).
     * @return Enrollment mới, hoặc null nếu là sự kiện trùng / đã ghi danh trước đó.
     */
    @Transactional
    public Enrollment enrollFromOrder(UUID eventId, UUID userId, UUID courseId, UUID orderId) {
        if (processedEventRepository.existsById(eventId)) {
            log.info("Skip duplicate order.paid event {}", eventId);
            return null;
        }
        processedEventRepository.save(new ProcessedEvent(eventId, "order.paid"));
        if (enrollmentRepository.findByUserIdAndCourseId(userId, courseId).isPresent()) {
            log.info("User {} already enrolled in course {}", userId, courseId);
            return null;
        }
        Enrollment e = new Enrollment();
        e.setUserId(userId);
        e.setCourseId(courseId);
        e.setOrderId(orderId);
        enrollmentRepository.save(e);
        log.info("Enrolled user {} into course {}", userId, courseId);
        return e;
    }

    @Transactional(readOnly = true)
    public List<EnrollmentDto> myEnrollments(UUID userId) {
        return enrollmentRepository.findByUserIdOrderByEnrolledAtDesc(userId).stream().map(this::toDto).toList();
    }

    public AccessCheckResponse check(UUID userId, UUID courseId) {
        return accessCache.resolveEnrollmentId(userId, courseId)
                .map(id -> new AccessCheckResponse(true, id))
                .orElse(new AccessCheckResponse(false, null));
    }

    /** course.updated -> cập nhật tổng số bài học và tính lại % tiến độ cho học viên khóa đó. */
    @Transactional
    public void handleCourseUpdated(UUID eventId, UUID courseId, int totalLessons) {
        if (processedEventRepository.existsById(eventId)) {
            return;
        }
        processedEventRepository.save(new ProcessedEvent(eventId, "course.updated"));
        CourseStats stats = statsRepository.findById(courseId).orElseGet(() -> new CourseStats(courseId, 0));
        stats.setTotalLessons(totalLessons);
        stats.setUpdatedAt(LocalDateTime.now());
        statsRepository.save(stats);
        progressRepository.flush();
        int n = enrollmentRepository.recalculateProgressForCourse(courseId, totalLessons);
        log.info("course.updated {} totalLessons={} -> recalculated {} enrollments", courseId, totalLessons, n);
    }

    /** Tổng số bài học: bảng course_stats cục bộ, nếu thiếu thì hỏi course-service và lưu lại. */
    @Transactional
    public int totalLessons(UUID courseId) {
        return statsRepository.findById(courseId).map(CourseStats::getTotalLessons).orElseGet(() ->
                courseClient.getCourse(courseId).map(info -> {
                    statsRepository.save(new CourseStats(courseId, (int) info.totalLessons()));
                    return (int) info.totalLessons();
                }).orElse(0));
    }

    EnrollmentDto toDto(Enrollment e) {
        return new EnrollmentDto(e.getId(), e.getUserId(), e.getCourseId(), e.getOrderId(), e.getStatus(),
                e.getProgressPercent(), e.getEnrolledAt(), e.getCompletedAt(), e.getLastAccessedAt());
    }

    Enrollment requireEnrollment(UUID userId, UUID courseId) {
        return enrollmentRepository.findByUserIdAndCourseId(userId, courseId)
                .filter(e -> "ACTIVE".equals(e.getStatus()))
                .orElseThrow(() -> ApiException.forbidden("Bạn chưa ghi danh khóa học này"));
    }
}
