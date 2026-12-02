package com.elearning.course.repository;

import com.elearning.course.entity.Lesson;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface LessonRepository extends JpaRepository<Lesson, UUID> {

    List<Lesson> findBySectionIdInOrderBySortOrderAsc(Collection<UUID> sectionIds);

    @Query("select count(l) from Lesson l where l.sectionId in (select s.id from Section s where s.courseId = :courseId)")
    long countByCourseId(@Param("courseId") UUID courseId);

    @Query("select coalesce(sum(l.durationSec), 0) from Lesson l where l.sectionId in (select s.id from Section s where s.courseId = :courseId)")
    long sumDurationByCourseId(@Param("courseId") UUID courseId);
}
