package com.elearning.course.service;

import com.elearning.course.dto.CourseDetail;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * Redis: cache chi tiết khóa học (Cache-Aside) và bộ đếm chỗ trống (course:seats:{id}).
 * Bộ đếm chỗ là "nguồn sự thật" cho việc giữ chỗ; order-service trừ/hoàn nguyên tử bằng Lua.
 */
@Service
public class CourseCacheService {

    private static final String DETAIL_KEY = "course:detail:";
    private static final String SEATS_KEY = "course:seats:";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final Duration detailTtl;

    public CourseCacheService(StringRedisTemplate redis, ObjectMapper objectMapper,
                              @Value("${app.cache.course-detail-ttl-minutes}") long ttlMinutes) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.detailTtl = Duration.ofMinutes(ttlMinutes);
    }

    public Optional<CourseDetail> getDetail(UUID id) {
        String json = redis.opsForValue().get(DETAIL_KEY + id);
        return json == null ? Optional.empty() : Optional.of(objectMapper.readValue(json, CourseDetail.class));
    }

    public void putDetail(CourseDetail detail) {
        redis.opsForValue().set(DETAIL_KEY + detail.id(), objectMapper.writeValueAsString(detail), detailTtl);
    }

    public void evictDetail(UUID id) {
        redis.delete(DETAIL_KEY + id);
    }

    // ---------- Seats ----------
    public Integer getSeats(UUID id) {
        String v = redis.opsForValue().get(SEATS_KEY + id);
        return v == null ? null : Integer.valueOf(v);
    }

    /** Khởi tạo bộ đếm nếu chưa có (không ghi đè khi đang có giữ chỗ). */
    public void initSeatsIfAbsent(UUID id, int seats) {
        redis.opsForValue().setIfAbsent(SEATS_KEY + id, String.valueOf(seats));
    }

    public void adjustSeats(UUID id, int delta) {
        redis.opsForValue().increment(SEATS_KEY + id, delta);
    }

    public void setSeats(UUID id, int seats) {
        redis.opsForValue().set(SEATS_KEY + id, String.valueOf(seats));
    }

    public void deleteSeats(UUID id) {
        redis.delete(SEATS_KEY + id);
    }
}
