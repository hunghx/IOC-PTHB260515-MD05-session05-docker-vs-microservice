package com.elearning.enrollment.repository;

import com.elearning.enrollment.entity.CourseStats;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CourseStatsRepository extends JpaRepository<CourseStats, UUID> {
}
