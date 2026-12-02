package com.elearning.course.web;

import com.elearning.course.dto.*;
import com.elearning.course.entity.Category;
import com.elearning.course.service.CourseService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Header X-User-Id do API Gateway/Auth truyền xuống (demo: chưa có Identity service).
 */
@RestController
@RequestMapping("/api/v1")
public class CourseController {

    private final CourseService courseService;

    public CourseController(CourseService courseService) {
        this.courseService = courseService;
    }

    @GetMapping("/categories")
    public List<Category> categories() {
        return courseService.listCategories();
    }

    @GetMapping("/courses")
    public PageResponse<CourseSummary> list(@RequestParam(required = false) UUID categoryId,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "10") int size) {
        return courseService.list(categoryId, page, size);
    }

    @GetMapping("/courses/{id}")
    public CourseDetail detail(@PathVariable UUID id) {
        return courseService.getDetail(id);
    }

    @PostMapping("/courses")
    @ResponseStatus(HttpStatus.CREATED)
    public CourseDetail create(@RequestHeader("X-User-Id") UUID userId, @Valid @RequestBody CourseRequest req) {
        return courseService.create(userId, req);
    }

    @PutMapping("/courses/{id}")
    public CourseDetail update(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID userId,
                               @Valid @RequestBody CourseRequest req) {
        return courseService.update(id, userId, req);
    }

    @PostMapping("/courses/{id}/publish")
    public CourseDetail publish(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID userId) {
        return courseService.publish(id, userId);
    }

    @PostMapping("/courses/{id}/archive")
    public CourseDetail archive(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID userId) {
        return courseService.archive(id, userId);
    }

    @PostMapping("/courses/{id}/sections")
    @ResponseStatus(HttpStatus.CREATED)
    public SectionDto addSection(@PathVariable UUID id, @RequestHeader("X-User-Id") UUID userId,
                                 @Valid @RequestBody SectionRequest req) {
        return courseService.addSection(id, userId, req);
    }

    @PostMapping("/sections/{sectionId}/lessons")
    @ResponseStatus(HttpStatus.CREATED)
    public LessonDto addLesson(@PathVariable UUID sectionId, @RequestHeader("X-User-Id") UUID userId,
                               @Valid @RequestBody LessonRequest req) {
        return courseService.addLesson(sectionId, userId, req);
    }
}
