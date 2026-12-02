package com.elearning.course.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Entity
@Table(name = "lessons")
@Getter
@Setter
@NoArgsConstructor
public class Lesson {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "section_id", nullable = false)
    private UUID sectionId;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, length = 20)
    private String type = "VIDEO";

    @Column(name = "video_url", length = 500)
    private String videoUrl;

    @Column(name = "duration_sec", nullable = false)
    private int durationSec;

    @Column(name = "is_preview", nullable = false)
    private boolean preview;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
}
