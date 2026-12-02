package com.elearning.order.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Giữ chỗ nguyên tử trên Redis bằng Lua script.
 * <pre>
 *  course:seats:{courseId}  : bộ đếm chỗ trống (khởi tạo bởi course-service)
 *  seat:hold:{orderId}      : marker giữ chỗ, TTL = thời gian giữ chỗ
 * </pre>
 * Trạng thái đơn trong PostgreSQL (seat_reserved) là nguồn quyết định khi hoàn chỗ -> tránh hoàn trùng.
 */
@Service
public class SeatReservationService {

    private static final Logger log = LoggerFactory.getLogger(SeatReservationService.class);

    public static final long RESERVED = 1;
    public static final long OUT_OF_SEATS = 0;
    public static final long COUNTER_MISSING = -1;

    private static final String RESERVE_LUA = """
            local seats = redis.call('GET', KEYS[1])
            if not seats then return -1 end
            if tonumber(seats) <= 0 then return 0 end
            redis.call('DECR', KEYS[1])
            redis.call('SET', KEYS[2], ARGV[1], 'EX', tonumber(ARGV[2]))
            return 1
            """;

    private static final String RELEASE_LUA = """
            redis.call('INCR', KEYS[1])
            redis.call('DEL', KEYS[2])
            return 1
            """;

    private final StringRedisTemplate redis;
    private final DefaultRedisScript<Long> reserveScript = new DefaultRedisScript<>(RESERVE_LUA, Long.class);
    private final DefaultRedisScript<Long> releaseScript = new DefaultRedisScript<>(RELEASE_LUA, Long.class);
    private final long holdSeconds;

    public SeatReservationService(StringRedisTemplate redis,
                                  @Value("${app.order.hold-minutes}") long holdMinutes) {
        this.redis = redis;
        this.holdSeconds = holdMinutes * 60;
    }

    static String seatsKey(UUID courseId) {
        return "course:seats:" + courseId;
    }

    static String holdKey(UUID orderId) {
        return "seat:hold:" + orderId;
    }

    /**
     * @param fallbackSeats số chỗ từ course-service, dùng khởi tạo lại bộ đếm nếu Redis bị mất key
     * @return true nếu giữ chỗ thành công, false nếu hết chỗ
     */
    public boolean reserve(UUID orderId, UUID courseId, UUID userId, Integer fallbackSeats) {
        long result = execReserve(orderId, courseId, userId);
        if (result == COUNTER_MISSING) {
            int seats = fallbackSeats == null ? 0 : fallbackSeats;
            redis.opsForValue().setIfAbsent(seatsKey(courseId), String.valueOf(seats));
            log.warn("Seat counter for course {} was missing, re-initialised with {}", courseId, seats);
            result = execReserve(orderId, courseId, userId);
        }
        return result == RESERVED;
    }

    private long execReserve(UUID orderId, UUID courseId, UUID userId) {
        Long r = redis.execute(reserveScript, List.of(seatsKey(courseId), holdKey(orderId)),
                courseId + ":" + userId, String.valueOf(holdSeconds));
        return r == null ? COUNTER_MISSING : r;
    }

    /** Hoàn lại 1 chỗ (đơn hết hạn / hủy / lỗi tạo đơn). */
    public void release(UUID orderId, UUID courseId) {
        redis.execute(releaseScript, List.of(seatsKey(courseId), holdKey(orderId)));
        log.info("Released seat for order {} (course {})", orderId, courseId);
    }

    /** Thanh toán thành công: chỉ xóa marker, bộ đếm giữ nguyên (chỗ đã bán). */
    public void confirm(UUID orderId) {
        redis.delete(holdKey(orderId));
    }
}
