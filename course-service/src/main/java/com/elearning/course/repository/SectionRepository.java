package com.elearning.course.repository;

import com.elearning.course.entity.Section;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SectionRepository extends JpaRepository<Section, UUID> {
    List<Section> findByCourseIdOrderBySortOrderAsc(UUID courseId);
}
