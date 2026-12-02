package com.elearning.enrollment.repository;

import com.elearning.enrollment.entity.Enrollment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EnrollmentRepository extends JpaRepository<Enrollment, UUID> {

    Optional<Enrollment> findByUserIdAndCourseId(UUID userId, UUID courseId);

    List<Enrollment> findByUserIdOrderByEnrolledAtDesc(UUID userId);

    /** Tính lại % tiến độ cho mọi học viên của khóa học khi tổng số bài học thay đổi. */
    @Modifying
    @Query(value = """
            update enrollments e set progress_percent = case when :total <= 0 then 0
              else least(100, round((select count(*) from lesson_progress lp
                                     where lp.enrollment_id = e.id and lp.is_completed) * 100.0 / :total, 2)) end
            where e.course_id = :courseId
            """, nativeQuery = true)
    int recalculateProgressForCourse(@Param("courseId") UUID courseId, @Param("total") int total);
}
