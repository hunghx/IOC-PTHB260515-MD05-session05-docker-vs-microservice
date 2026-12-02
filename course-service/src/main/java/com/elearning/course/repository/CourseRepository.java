package com.elearning.course.repository;

import com.elearning.course.entity.Course;
import com.elearning.course.entity.CourseStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface CourseRepository extends JpaRepository<Course, UUID> {

    Page<Course> findByStatus(CourseStatus status, Pageable pageable);

    Page<Course> findByStatusAndCategoryId(CourseStatus status, UUID categoryId, Pageable pageable);

    List<Course> findByHasSeatLimitTrueAndStatus(CourseStatus status);

    boolean existsBySlug(String slug);

    /** Trừ 1 chỗ trong DB một cách nguyên tử; trả về 0 nếu không còn chỗ. */
    @Modifying
    @Query("""
            update Course c set c.availableSeats = c.availableSeats - 1, c.updatedAt = CURRENT_TIMESTAMP
            where c.id = :id and c.hasSeatLimit = true and c.availableSeats > 0
            """)
    int decrementSeat(@Param("id") UUID id);
}
