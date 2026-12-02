package com.elearning.enrollment.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "course_stats")
@Getter
@Setter
@NoArgsConstructor
public class CourseStats {

    @Id
    @Column(name = "course_id")
    private UUID courseId;

    @Column(name = "total_lessons", nullable = false)
    private int totalLessons;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();

    public CourseStats(UUID courseId, int totalLessons) {
        this.courseId = courseId;
        this.totalLessons = totalLessons;
    }
}
