package com.elearning.course.web;

import com.elearning.course.dto.CoursePricing;
import com.elearning.course.service.CourseService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** API nội bộ (service-to-service qua Eureka). Gateway KHÔNG expose /internal/**. */
@RestController
@RequestMapping("/internal/courses")
public class InternalCourseController {

    private final CourseService courseService;

    public InternalCourseController(CourseService courseService) {
        this.courseService = courseService;
    }

    @GetMapping("/{id}/pricing")
    public CoursePricing pricing(@PathVariable UUID id) {
        return courseService.getPricing(id);
    }
}
