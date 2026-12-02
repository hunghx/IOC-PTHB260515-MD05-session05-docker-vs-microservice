package com.elearning.enrollment.service;

import com.elearning.enrollment.entity.Enrollment;
import com.elearning.enrollment.repository.EnrollmentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * Cache quyền truy cập: enrollment:access:{userId}:{courseId} = enrollmentId (chỉ cache khi ACTIVE).
 */
@Service
public class AccessCacheService {

    private final StringRedisTemplate redis;
    private final EnrollmentRepository enrollmentRepository;
    private final Duration ttl;

    public AccessCacheService(StringRedisTemplate redis, EnrollmentRepository enrollmentRepository,
                              @Value("${app.cache.access-ttl-minutes}") long ttlMinutes) {
        this.redis = redis;
        this.enrollmentRepository = enrollmentRepository;
        this.ttl = Duration.ofMinutes(ttlMinutes);
    }

    private static String key(UUID userId, UUID courseId) {
        return "enrollment:access:" + userId + ":" + courseId;
    }

    public void put(UUID userId, UUID courseId, UUID enrollmentId) {
        redis.opsForValue().set(key(userId, courseId), enrollmentId.toString(), ttl);
    }

    /** Cache hit -> trả ngay; miss -> hỏi PostgreSQL rồi nạp cache. Trả empty nếu chưa ghi danh/bị thu hồi. */
    public Optional<UUID> resolveEnrollmentId(UUID userId, UUID courseId) {
        String cached = redis.opsForValue().get(key(userId, courseId));
        if (cached != null) {
            return Optional.of(UUID.fromString(cached));
        }
        Optional<Enrollment> e = enrollmentRepository.findByUserIdAndCourseId(userId, courseId)
                .filter(en -> "ACTIVE".equals(en.getStatus()));
        e.ifPresent(en -> put(userId, courseId, en.getId()));
        return e.map(Enrollment::getId);
    }
}
