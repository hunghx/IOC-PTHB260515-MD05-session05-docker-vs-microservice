package com.elearning.enrollment.service;

import com.elearning.enrollment.dto.*;
import com.elearning.enrollment.entity.Enrollment;
import com.elearning.enrollment.entity.LessonProgress;
import com.elearning.enrollment.repository.EnrollmentRepository;
import com.elearning.enrollment.repository.LessonProgressRepository;
import com.elearning.enrollment.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Tracking tiến độ chịu tải cao: heartbeat ghi vào Redis Hash (progress:buffer:{enrollmentId}),
 * job định kỳ flush hàng loạt xuống PostgreSQL (Write-Behind).
 */
@Service
public class ProgressService {

    private static final Logger log = LoggerFactory.getLogger(ProgressService.class);

    private static final String BUFFER_KEY = "progress:buffer:";
    private static final String DIRTY_SET = "progress:dirty";

    /** Đọc toàn bộ hash và xóa trong một bước nguyên tử -> không mất heartbeat đến giữa chừng. */
    private static final String GRAB_LUA = """
            local d = redis.call('HGETALL', KEYS[1])
            redis.call('DEL', KEYS[1])
            return d
            """;

    private final StringRedisTemplate redis;
    private final AccessCacheService accessCache;
    private final EnrollmentService enrollmentService;
    private final EnrollmentRepository enrollmentRepository;
    private final LessonProgressRepository progressRepository;
    private final TransactionTemplate tx;
    @SuppressWarnings("rawtypes")
    private final DefaultRedisScript<List> grabScript = new DefaultRedisScript<>(GRAB_LUA, List.class);

    public ProgressService(StringRedisTemplate redis, AccessCacheService accessCache,
                           EnrollmentService enrollmentService, EnrollmentRepository enrollmentRepository,
                           LessonProgressRepository progressRepository, PlatformTransactionManager txManager) {
        this.redis = redis;
        this.accessCache = accessCache;
        this.enrollmentService = enrollmentService;
        this.enrollmentRepository = enrollmentRepository;
        this.progressRepository = progressRepository;
        this.tx = new TransactionTemplate(txManager);
    }

    /** Heartbeat: chỉ chạm Redis (kiểm tra quyền qua cache) -> phản hồi nhanh. */
    public void heartbeat(UUID userId, HeartbeatRequest req) {
        UUID enrollmentId = accessCache.resolveEnrollmentId(userId, req.courseId())
                .orElseThrow(() -> ApiException.forbidden("Bạn chưa ghi danh khóa học này"));
        String key = BUFFER_KEY + enrollmentId;
        redis.opsForHash().put(key, req.lessonId().toString(), String.valueOf(req.watchedSec()));
        redis.expire(key, Duration.ofHours(1));
        redis.opsForSet().add(DIRTY_SET, enrollmentId.toString());
    }

    /** Đánh dấu hoàn thành bài học ngay (ghi DB) và tính lại % tiến độ khóa học. */
    public EnrollmentDto completeLesson(UUID userId, CompleteLessonRequest req) {
        Enrollment enrollment = enrollmentService.requireEnrollment(userId, req.courseId());
        int total = enrollmentService.totalLessons(req.courseId());
        Object buffered = redis.opsForHash().get(BUFFER_KEY + enrollment.getId(), req.lessonId().toString());

        return tx.execute(status -> {
            Enrollment e = enrollmentRepository.findById(enrollment.getId()).orElseThrow();
            LessonProgress lp = progressRepository.findByEnrollmentIdAndLessonId(e.getId(), req.lessonId())
                    .orElseGet(() -> {
                        LessonProgress n = new LessonProgress();
                        n.setEnrollmentId(e.getId());
                        n.setLessonId(req.lessonId());
                        return n;
                    });
            if (buffered != null) {
                lp.setLastWatchedSec(Integer.parseInt(buffered.toString()));
            }
            if (!lp.isCompleted()) {
                lp.setCompleted(true);
                lp.setCompletedAt(LocalDateTime.now());
            }
            lp.setUpdatedAt(LocalDateTime.now());
            progressRepository.saveAndFlush(lp);

            long done = progressRepository.countByEnrollmentIdAndCompletedTrue(e.getId());
            BigDecimal percent = total <= 0 ? BigDecimal.ZERO
                    : BigDecimal.valueOf(done * 100.0 / total).setScale(2, RoundingMode.HALF_UP)
                    .min(BigDecimal.valueOf(100));
            e.setProgressPercent(percent);
            e.setLastAccessedAt(LocalDateTime.now());
            if (percent.compareTo(BigDecimal.valueOf(100)) >= 0 && e.getCompletedAt() == null) {
                e.setCompletedAt(LocalDateTime.now());
            }
            return enrollmentService.toDto(enrollmentRepository.save(e));
        });
    }

    /** Tiến độ chi tiết: dữ liệu DB, ghi đè vị trí xem mới nhất đang nằm trong buffer Redis. */
    public ProgressResponse getProgress(UUID userId, UUID courseId) {
        Enrollment e = enrollmentService.requireEnrollment(userId, courseId);
        Map<Object, Object> buffer = redis.opsForHash().entries(BUFFER_KEY + e.getId());
        Map<UUID, LessonProgressDto> merged = new LinkedHashMap<>();
        progressRepository.findByEnrollmentId(e.getId()).forEach(lp ->
                merged.put(lp.getLessonId(), new LessonProgressDto(lp.getLessonId(), lp.getLastWatchedSec(), lp.isCompleted())));
        buffer.forEach((lessonId, sec) -> {
            UUID id = UUID.fromString(lessonId.toString());
            LessonProgressDto old = merged.get(id);
            merged.put(id, new LessonProgressDto(id, Integer.parseInt(sec.toString()), old != null && old.completed()));
        });
        return new ProgressResponse(enrollmentService.toDto(e), new ArrayList<>(merged.values()));
    }

    // ===================== Write-behind flush =====================

    @Scheduled(fixedDelayString = "${app.progress.flush-interval-ms}")
    public void flushAll() {
        Set<String> dirty = redis.opsForSet().members(DIRTY_SET);
        if (dirty == null || dirty.isEmpty()) {
            return;
        }
        for (String enrollmentId : dirty) {
            redis.opsForSet().remove(DIRTY_SET, enrollmentId);
            try {
                flushOne(UUID.fromString(enrollmentId));
            } catch (Exception ex) {
                log.error("Flush progress failed for enrollment {}: {}", enrollmentId, ex.getMessage());
            }
        }
    }

    @SuppressWarnings("unchecked")
    void flushOne(UUID enrollmentId) {
        String key = BUFFER_KEY + enrollmentId;
        List<Object> flat = redis.execute(grabScript, List.of(key));
        if (flat == null || flat.isEmpty()) {
            return;
        }
        Map<UUID, Integer> positions = new LinkedHashMap<>();
        for (int i = 0; i + 1 < flat.size(); i += 2) {
            positions.put(UUID.fromString(flat.get(i).toString()), Integer.parseInt(flat.get(i + 1).toString()));
        }
        try {
            tx.executeWithoutResult(status -> {
                positions.forEach((lessonId, sec) -> {
                    LessonProgress lp = progressRepository.findByEnrollmentIdAndLessonId(enrollmentId, lessonId)
                            .orElseGet(() -> {
                                LessonProgress n = new LessonProgress();
                                n.setEnrollmentId(enrollmentId);
                                n.setLessonId(lessonId);
                                return n;
                            });
                    lp.setLastWatchedSec(sec);
                    lp.setUpdatedAt(LocalDateTime.now());
                    progressRepository.save(lp);
                });
                enrollmentRepository.findById(enrollmentId).ifPresent(e -> {
                    e.setLastAccessedAt(LocalDateTime.now());
                    enrollmentRepository.save(e);
                });
            });
            log.info("Flushed {} progress rows for enrollment {}", positions.size(), enrollmentId);
        } catch (RuntimeException ex) {
            // DB lỗi: trả dữ liệu về Redis (không ghi đè heartbeat mới hơn) để lần flush sau thử lại
            positions.forEach((lessonId, sec) ->
                    redis.opsForHash().putIfAbsent(key, lessonId.toString(), String.valueOf(sec)));
            redis.opsForSet().add(DIRTY_SET, enrollmentId.toString());
            throw ex;
        }
    }
}
