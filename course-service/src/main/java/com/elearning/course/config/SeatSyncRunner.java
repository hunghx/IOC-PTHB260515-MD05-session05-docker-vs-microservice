package com.elearning.course.config;

import com.elearning.course.service.CourseService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Nạp bộ đếm chỗ trống từ PostgreSQL lên Redis khi khởi động (SETNX, không ghi đè). */
@Component
public class SeatSyncRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeatSyncRunner.class);

    private final CourseService courseService;

    public SeatSyncRunner(CourseService courseService) {
        this.courseService = courseService;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            courseService.syncSeatsToRedis();
            log.info("Seat counters synced to Redis");
        } catch (Exception e) {
            log.warn("Could not sync seats to Redis at startup: {}", e.getMessage());
        }
    }
}
