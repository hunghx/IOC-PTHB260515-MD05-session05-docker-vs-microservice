package com.elearning.course.service;

import com.elearning.course.dto.*;
import com.elearning.course.entity.*;
import com.elearning.course.repository.*;
import com.elearning.course.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class CourseService {

    private static final Logger log = LoggerFactory.getLogger(CourseService.class);

    private final CourseRepository courseRepository;
    private final SectionRepository sectionRepository;
    private final LessonRepository lessonRepository;
    private final CategoryRepository categoryRepository;
    private final ProcessedEventRepository processedEventRepository;
    private final CourseCacheService cache;
    private final ApplicationEventPublisher events;

    public CourseService(CourseRepository courseRepository, SectionRepository sectionRepository,
                         LessonRepository lessonRepository, CategoryRepository categoryRepository,
                         ProcessedEventRepository processedEventRepository, CourseCacheService cache,
                         ApplicationEventPublisher events) {
        this.courseRepository = courseRepository;
        this.sectionRepository = sectionRepository;
        this.lessonRepository = lessonRepository;
        this.categoryRepository = categoryRepository;
        this.processedEventRepository = processedEventRepository;
        this.cache = cache;
        this.events = events;
    }

    // ===================== READ =====================

    public List<Category> listCategories() {
        return categoryRepository.findAllByOrderByDisplayOrderAsc();
    }

    @Transactional(readOnly = true)
    public PageResponse<CourseSummary> list(UUID categoryId, int page, int size) {
        PageRequest pr = PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Course> result = categoryId == null
                ? courseRepository.findByStatus(CourseStatus.PUBLISHED, pr)
                : courseRepository.findByStatusAndCategoryId(CourseStatus.PUBLISHED, categoryId, pr);
        return PageResponse.of(result.map(c -> new CourseSummary(c.getId(), c.getTitle(), c.getSlug(), c.getPrice(),
                c.getDiscountPrice(), c.isHasSeatLimit(), liveSeats(c), c.getStatus().name())));
    }

    /** Cache-Aside: Redis -> miss -> PostgreSQL -> set cache. */
    public CourseDetail getDetail(UUID id) {
        CourseDetail detail = cache.getDetail(id).orElseGet(() -> {
            CourseDetail loaded = loadDetailFromDb(id);
            cache.putDetail(loaded);
            return loaded;
        });
        if (detail.hasSeatLimit()) {
            Integer seats = cache.getSeats(id);
            if (seats != null) {
                return detail.withAvailableSeats(seats);
            }
        }
        return detail;
    }

    @Transactional(readOnly = true)
    public CoursePricing getPricing(UUID id) {
        Course c = findCourse(id);
        return new CoursePricing(c.getId(), c.getTitle(), c.getPrice(), c.effectivePrice(), c.isHasSeatLimit(),
                liveSeats(c), c.getStatus().name(), lessonRepository.countByCourseId(id));
    }

    @Transactional(readOnly = true)
    CourseDetail loadDetailFromDb(UUID id) {
        Course c = findCourse(id);
        List<Section> sections = sectionRepository.findByCourseIdOrderBySortOrderAsc(id);
        Map<UUID, List<LessonDto>> lessonsBySection = sections.isEmpty() ? Map.of()
                : lessonRepository.findBySectionIdInOrderBySortOrderAsc(
                                sections.stream().map(Section::getId).toList()).stream()
                        .collect(Collectors.groupingBy(Lesson::getSectionId, LinkedHashMap::new,
                                Collectors.mapping(l -> new LessonDto(l.getId(), l.getTitle(), l.getType(),
                                        l.getVideoUrl(), l.getDurationSec(), l.isPreview(), l.getSortOrder()),
                                        Collectors.toList())));
        List<SectionDto> sectionDtos = sections.stream()
                .map(s -> new SectionDto(s.getId(), s.getTitle(), s.getSortOrder(),
                        lessonsBySection.getOrDefault(s.getId(), List.of())))
                .toList();
        return new CourseDetail(c.getId(), c.getInstructorId(), c.getCategoryId(), c.getTitle(), c.getSlug(),
                c.getDescription(), c.getPrice(), c.getDiscountPrice(), c.effectivePrice(), c.isHasSeatLimit(),
                c.getMaxSeats(), c.getAvailableSeats(), c.getStatus().name(),
                lessonRepository.countByCourseId(id), lessonRepository.sumDurationByCourseId(id), sectionDtos);
    }

    // ===================== WRITE (Instructor) =====================

    @Transactional
    public CourseDetail create(UUID instructorId, CourseRequest req) {
        if (courseRepository.existsBySlug(req.slug())) {
            throw ApiException.conflict("Slug đã tồn tại: " + req.slug());
        }
        validateSeats(req);
        Course c = new Course();
        c.setInstructorId(instructorId);
        apply(c, req);
        c.setStatus(CourseStatus.DRAFT);
        if (req.hasSeatLimit()) {
            c.setAvailableSeats(req.maxSeats());
        }
        courseRepository.save(c);
        events.publishEvent(new CourseChangedEvent(c.getId(), false));
        return loadDetailFromDb(c.getId());
    }

    @Transactional
    public CourseDetail update(UUID id, UUID instructorId, CourseRequest req) {
        Course c = findOwned(id, instructorId);
        validateSeats(req);
        boolean hadLimit = c.isHasSeatLimit();
        Integer oldMax = c.getMaxSeats();
        apply(c, req);

        if (req.hasSeatLimit() && hadLimit) {
            // đổi sức chứa: điều chỉnh số chỗ trống theo chênh lệch, đồng bộ cả Redis
            int delta = req.maxSeats() - oldMax;
            int newAvailable = Math.max(0, c.getAvailableSeats() + delta);
            c.setAvailableSeats(Math.min(newAvailable, req.maxSeats()));
            if (c.getStatus() == CourseStatus.PUBLISHED) {
                cache.adjustSeats(id, delta);
            }
        } else if (req.hasSeatLimit()) {
            c.setAvailableSeats(req.maxSeats());
            if (c.getStatus() == CourseStatus.PUBLISHED) {
                cache.setSeats(id, req.maxSeats());
            }
        } else if (hadLimit) {
            c.setMaxSeats(null);
            c.setAvailableSeats(null);
            cache.deleteSeats(id);
        }
        courseRepository.save(c);
        events.publishEvent(new CourseChangedEvent(id, true));
        return loadDetailFromDb(id);
    }

    @Transactional
    public CourseDetail publish(UUID id, UUID instructorId) {
        Course c = findOwned(id, instructorId);
        if (lessonRepository.countByCourseId(id) == 0) {
            throw ApiException.badRequest("Khóa học cần ít nhất 1 bài học trước khi xuất bản");
        }
        c.setStatus(CourseStatus.PUBLISHED);
        courseRepository.save(c);
        if (c.isHasSeatLimit()) {
            cache.initSeatsIfAbsent(id, c.getAvailableSeats());
        }
        events.publishEvent(new CourseChangedEvent(id, true));
        return loadDetailFromDb(id);
    }

    @Transactional
    public CourseDetail archive(UUID id, UUID instructorId) {
        Course c = findOwned(id, instructorId);
        c.setStatus(CourseStatus.ARCHIVED);
        courseRepository.save(c);
        events.publishEvent(new CourseChangedEvent(id, true));
        return loadDetailFromDb(id);
    }

    @Transactional
    public SectionDto addSection(UUID courseId, UUID instructorId, SectionRequest req) {
        findOwned(courseId, instructorId);
        Section s = new Section();
        s.setCourseId(courseId);
        s.setTitle(req.title());
        s.setSortOrder(req.sortOrder());
        sectionRepository.save(s);
        events.publishEvent(new CourseChangedEvent(courseId, false));
        return new SectionDto(s.getId(), s.getTitle(), s.getSortOrder(), List.of());
    }

    @Transactional
    public LessonDto addLesson(UUID sectionId, UUID instructorId, LessonRequest req) {
        Section s = sectionRepository.findById(sectionId)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy chương " + sectionId));
        findOwned(s.getCourseId(), instructorId);
        Lesson l = new Lesson();
        l.setSectionId(sectionId);
        l.setTitle(req.title());
        l.setType(req.type() == null ? "VIDEO" : req.type());
        l.setVideoUrl(req.videoUrl());
        l.setDurationSec(req.durationSec());
        l.setPreview(req.preview());
        l.setSortOrder(req.sortOrder());
        lessonRepository.save(l);
        // tổng số bài học thay đổi -> thông báo enrollment-service tính lại % tiến độ
        events.publishEvent(new CourseChangedEvent(s.getCourseId(), true));
        return new LessonDto(l.getId(), l.getTitle(), l.getType(), l.getVideoUrl(), l.getDurationSec(),
                l.isPreview(), l.getSortOrder());
    }

    // ===================== KAFKA HANDLERS =====================

    /** order.paid -> chốt trừ chỗ trong PostgreSQL (idempotent theo eventId). */
    @Transactional
    public void handleOrderPaid(UUID eventId, UUID courseId) {
        if (processedEventRepository.existsById(eventId)) {
            log.info("Skip duplicate event {}", eventId);
            return;
        }
        Course c = courseRepository.findById(courseId).orElse(null);
        if (c != null && c.isHasSeatLimit()) {
            int updated = courseRepository.decrementSeat(courseId);
            if (updated == 0) {
                log.warn("order.paid for course {} but DB has no seats left (eventId={})", courseId, eventId);
            }
        }
        processedEventRepository.save(new ProcessedEvent(eventId, "order.paid"));
        events.publishEvent(new CourseChangedEvent(courseId, false));
    }

    /** order.expired -> chỉ cần làm mới cache (DB chưa từng trừ chỗ cho đơn chưa thanh toán). */
    @Transactional
    public void handleOrderExpired(UUID eventId, UUID courseId) {
        if (processedEventRepository.existsById(eventId)) {
            return;
        }
        processedEventRepository.save(new ProcessedEvent(eventId, "order.expired"));
        events.publishEvent(new CourseChangedEvent(courseId, false));
    }

    /** Đồng bộ bộ đếm chỗ Redis lúc khởi động. */
    @Transactional(readOnly = true)
    public void syncSeatsToRedis() {
        courseRepository.findByHasSeatLimitTrueAndStatus(CourseStatus.PUBLISHED)
                .forEach(c -> cache.initSeatsIfAbsent(c.getId(), c.getAvailableSeats()));
    }

    // ===================== helpers =====================

    private Integer liveSeats(Course c) {
        if (!c.isHasSeatLimit()) {
            return null;
        }
        Integer fromRedis = cache.getSeats(c.getId());
        return fromRedis != null ? fromRedis : c.getAvailableSeats();
    }

    private Course findCourse(UUID id) {
        return courseRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy khóa học " + id));
    }

    private Course findOwned(UUID id, UUID instructorId) {
        Course c = findCourse(id);
        if (!c.getInstructorId().equals(instructorId)) {
            throw ApiException.forbidden("Bạn không phải chủ sở hữu khóa học này");
        }
        return c;
    }

    private void validateSeats(CourseRequest req) {
        if (req.hasSeatLimit() && (req.maxSeats() == null || req.maxSeats() <= 0)) {
            throw ApiException.badRequest("maxSeats phải > 0 khi hasSeatLimit = true");
        }
    }

    private void apply(Course c, CourseRequest req) {
        c.setTitle(req.title());
        c.setSlug(req.slug());
        c.setDescription(req.description());
        c.setPrice(req.price());
        c.setDiscountPrice(req.discountPrice());
        c.setCategoryId(req.categoryId());
        c.setHasSeatLimit(req.hasSeatLimit());
        c.setMaxSeats(req.hasSeatLimit() ? req.maxSeats() : null);
    }
}
