-- =====================================================================
-- INIT SCRIPT: Tạo 3 database (Database-per-Service), cấu trúc bảng & dữ liệu mẫu
-- PostgreSQL 14+  (gen_random_uuid() có sẵn từ PG13)
-- Chạy thủ công:  psql -U postgres -f sql/init.sql
-- Docker: được mount vào /docker-entrypoint-initdb.d/ (xem docker-compose.yml)
--
-- UUID mẫu dùng chung giữa các service (logical reference, không có FK chéo DB):
--   Học viên 1 (An)     : aaaaaaaa-0000-0000-0000-000000000001
--   Học viên 2 (Binh)   : aaaaaaaa-0000-0000-0000-000000000002
--   Học viên 3 (Chi)    : aaaaaaaa-0000-0000-0000-000000000003
--   Giảng viên (Dung)   : bbbbbbbb-0000-0000-0000-000000000001
--   Course Java         : cccccccc-0000-0000-0000-000000000001  (không giới hạn chỗ)
--   Course SpringCloud  : cccccccc-0000-0000-0000-000000000002  (cohort 5 chỗ, còn 3)
--   Course Flash Sale   : cccccccc-0000-0000-0000-000000000003  (2 chỗ, còn 1)
--   Course Draft        : cccccccc-0000-0000-0000-000000000004  (DRAFT)
-- =====================================================================

SELECT 'CREATE DATABASE course_db'     WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'course_db')\gexec
SELECT 'CREATE DATABASE order_db'      WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'order_db')\gexec
SELECT 'CREATE DATABASE enrollment_db' WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'enrollment_db')\gexec

-- =====================================================================
-- 1. COURSE_DB
-- =====================================================================
\connect course_db

CREATE TABLE IF NOT EXISTS categories (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name          VARCHAR(150) NOT NULL,
    slug          VARCHAR(150) NOT NULL UNIQUE,
    display_order INT          NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS courses (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    instructor_id   UUID           NOT NULL,                      -- logical ref
    category_id     UUID           REFERENCES categories (id),
    title           VARCHAR(255)   NOT NULL,
    slug            VARCHAR(255)   NOT NULL UNIQUE,
    description     TEXT,
    price           NUMERIC(12, 2) NOT NULL DEFAULT 0 CHECK (price >= 0),
    discount_price  NUMERIC(12, 2) CHECK (discount_price >= 0),
    has_seat_limit  BOOLEAN        NOT NULL DEFAULT FALSE,
    max_seats       INT,
    available_seats INT,
    status          VARCHAR(20)    NOT NULL DEFAULT 'DRAFT'
                    CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED')),
    version         INT            NOT NULL DEFAULT 0,            -- optimistic locking
    created_at      TIMESTAMP      NOT NULL DEFAULT now(),
    updated_at      TIMESTAMP      NOT NULL DEFAULT now(),
    CONSTRAINT chk_seats CHECK (
        (has_seat_limit = FALSE) OR
        (max_seats IS NOT NULL AND available_seats IS NOT NULL
         AND available_seats >= 0 AND available_seats <= max_seats))
);
CREATE INDEX IF NOT EXISTS idx_courses_category_status ON courses (category_id, status);
CREATE INDEX IF NOT EXISTS idx_courses_instructor ON courses (instructor_id);

CREATE TABLE IF NOT EXISTS sections (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    course_id  UUID         NOT NULL REFERENCES courses (id) ON DELETE CASCADE,
    title      VARCHAR(255) NOT NULL,
    sort_order INT          NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_sections_course_order ON sections (course_id, sort_order);

CREATE TABLE IF NOT EXISTS lessons (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    section_id   UUID         NOT NULL REFERENCES sections (id) ON DELETE CASCADE,
    title        VARCHAR(255) NOT NULL,
    type         VARCHAR(20)  NOT NULL DEFAULT 'VIDEO' CHECK (type IN ('VIDEO', 'ARTICLE', 'RESOURCE')),
    video_url    VARCHAR(500),
    duration_sec INT          NOT NULL DEFAULT 0,
    is_preview   BOOLEAN      NOT NULL DEFAULT FALSE,
    sort_order   INT          NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_lessons_section_order ON lessons (section_id, sort_order);

CREATE TABLE IF NOT EXISTS processed_events (
    event_id     UUID PRIMARY KEY,
    event_type   VARCHAR(100) NOT NULL,
    processed_at TIMESTAMP    NOT NULL DEFAULT now()
);

-- ---- Dữ liệu mẫu ----
INSERT INTO categories (id, name, slug, display_order) VALUES
 ('dddddddd-0000-0000-0000-000000000001', 'Lập trình Backend', 'lap-trinh-backend', 1),
 ('dddddddd-0000-0000-0000-000000000002', 'Cơ sở dữ liệu',     'co-so-du-lieu',     2),
 ('dddddddd-0000-0000-0000-000000000003', 'DevOps & Cloud',    'devops-cloud',      3)
ON CONFLICT DO NOTHING;

INSERT INTO courses (id, instructor_id, category_id, title, slug, description, price, discount_price,
                     has_seat_limit, max_seats, available_seats, status) VALUES
 ('cccccccc-0000-0000-0000-000000000001', 'bbbbbbbb-0000-0000-0000-000000000001',
  'dddddddd-0000-0000-0000-000000000001', 'Java Core từ Zero đến Hero', 'java-core-zero-to-hero',
  'Khóa học Java nền tảng: OOP, Collections, Stream, Concurrency.', 1200000, 990000, FALSE, NULL, NULL, 'PUBLISHED'),
 ('cccccccc-0000-0000-0000-000000000002', 'bbbbbbbb-0000-0000-0000-000000000001',
  'dddddddd-0000-0000-0000-000000000001', 'Spring Cloud Microservices (Lớp Cohort)', 'spring-cloud-microservices-cohort',
  'Lớp học trực tuyến có giới hạn sĩ số: Eureka, Gateway, Kafka, Redis.', 3500000, NULL, TRUE, 5, 3, 'PUBLISHED'),
 ('cccccccc-0000-0000-0000-000000000003', 'bbbbbbbb-0000-0000-0000-000000000001',
  'dddddddd-0000-0000-0000-000000000002', 'PostgreSQL Tuning - Flash Sale', 'postgresql-tuning-flash-sale',
  'Suất ưu đãi giới hạn: tối ưu truy vấn & index PostgreSQL.', 2000000, 499000, TRUE, 2, 1, 'PUBLISHED'),
 ('cccccccc-0000-0000-0000-000000000004', 'bbbbbbbb-0000-0000-0000-000000000001',
  'dddddddd-0000-0000-0000-000000000003', 'Docker & Kubernetes (Đang soạn)', 'docker-kubernetes-draft',
  'Khóa học đang soạn thảo, chưa xuất bản.', 1500000, NULL, FALSE, NULL, NULL, 'DRAFT')
ON CONFLICT DO NOTHING;

INSERT INTO sections (id, course_id, title, sort_order) VALUES
 ('eeeeeeee-0000-0000-0001-000000000001', 'cccccccc-0000-0000-0000-000000000001', 'Chương 1: Làm quen Java', 1),
 ('eeeeeeee-0000-0000-0001-000000000002', 'cccccccc-0000-0000-0000-000000000001', 'Chương 2: OOP',           2),
 ('eeeeeeee-0000-0000-0002-000000000001', 'cccccccc-0000-0000-0000-000000000002', 'Chương 1: Service Discovery', 1),
 ('eeeeeeee-0000-0000-0003-000000000001', 'cccccccc-0000-0000-0000-000000000003', 'Chương 1: Index nâng cao',    1)
ON CONFLICT DO NOTHING;

INSERT INTO lessons (id, section_id, title, type, video_url, duration_sec, is_preview, sort_order) VALUES
 ('ffffffff-0000-0000-0001-000000000001', 'eeeeeeee-0000-0000-0001-000000000001', 'Cài đặt JDK 17',      'VIDEO', 'https://cdn.example.com/java/1-1.m3u8', 600,  TRUE,  1),
 ('ffffffff-0000-0000-0001-000000000002', 'eeeeeeee-0000-0000-0001-000000000001', 'Biến & Kiểu dữ liệu', 'VIDEO', 'https://cdn.example.com/java/1-2.m3u8', 900,  FALSE, 2),
 ('ffffffff-0000-0000-0001-000000000003', 'eeeeeeee-0000-0000-0001-000000000002', 'Class & Object',      'VIDEO', 'https://cdn.example.com/java/2-1.m3u8', 1200, FALSE, 1),
 ('ffffffff-0000-0000-0001-000000000004', 'eeeeeeee-0000-0000-0001-000000000002', 'Kế thừa & Đa hình',   'VIDEO', 'https://cdn.example.com/java/2-2.m3u8', 1500, FALSE, 2),
 ('ffffffff-0000-0000-0002-000000000001', 'eeeeeeee-0000-0000-0002-000000000001', 'Eureka Server',       'VIDEO', 'https://cdn.example.com/sc/1-1.m3u8',   1800, TRUE,  1),
 ('ffffffff-0000-0000-0002-000000000002', 'eeeeeeee-0000-0000-0002-000000000001', 'Eureka Client',       'VIDEO', 'https://cdn.example.com/sc/1-2.m3u8',   1500, FALSE, 2),
 ('ffffffff-0000-0000-0003-000000000001', 'eeeeeeee-0000-0000-0003-000000000001', 'B-Tree & Partial Index','VIDEO','https://cdn.example.com/pg/1-1.m3u8',   2400, FALSE, 1)
ON CONFLICT DO NOTHING;

-- =====================================================================
-- 2. ORDER_DB
-- =====================================================================
\connect order_db

CREATE TABLE IF NOT EXISTS orders (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_code      VARCHAR(50)    NOT NULL UNIQUE,
    user_id         UUID           NOT NULL,                       -- logical ref
    total_amount    NUMERIC(12, 2) NOT NULL CHECK (total_amount >= 0),
    currency        VARCHAR(3)     NOT NULL DEFAULT 'VND',
    status          VARCHAR(20)    NOT NULL DEFAULT 'PENDING'
                    CHECK (status IN ('PENDING', 'PAID', 'EXPIRED', 'CANCELLED', 'REFUNDED')),
    seat_reserved   BOOLEAN        NOT NULL DEFAULT FALSE,
    idempotency_key VARCHAR(100)   NOT NULL UNIQUE,
    expires_at      TIMESTAMP      NOT NULL,
    created_at      TIMESTAMP      NOT NULL DEFAULT now(),
    updated_at      TIMESTAMP      NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_orders_user_created ON orders (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_orders_pending_expires ON orders (expires_at) WHERE status = 'PENDING';

CREATE TABLE IF NOT EXISTS order_items (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id              UUID           NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    course_id             UUID           NOT NULL,                  -- logical ref
    course_title_snapshot VARCHAR(255)   NOT NULL,
    price_snapshot        NUMERIC(12, 2) NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_order_items_order ON order_items (order_id);

CREATE TABLE IF NOT EXISTS payment_transactions (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id            UUID           NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    gateway             VARCHAR(20)    NOT NULL,
    gateway_txn_id      VARCHAR(100)   NOT NULL UNIQUE,
    amount              NUMERIC(12, 2) NOT NULL,
    status              VARCHAR(20)    NOT NULL CHECK (status IN ('INITIATED', 'SUCCESS', 'FAILED')),
    raw_webhook_payload TEXT,
    created_at          TIMESTAMP      NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS outbox_events (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type VARCHAR(50)  NOT NULL,
    aggregate_id   UUID         NOT NULL,
    topic          VARCHAR(100) NOT NULL,
    payload        TEXT         NOT NULL,
    status         VARCHAR(20)  NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED')),
    created_at     TIMESTAMP    NOT NULL DEFAULT now(),
    published_at   TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_outbox_pending ON outbox_events (created_at) WHERE status = 'PENDING';

-- ---- Dữ liệu mẫu ----
-- Đơn đã thanh toán (An mua Java Core)
INSERT INTO orders (id, order_code, user_id, total_amount, status, seat_reserved, idempotency_key, expires_at, created_at) VALUES
 ('99999999-0000-0000-0000-000000000001', 'ORD-20261201-0001', 'aaaaaaaa-0000-0000-0000-000000000001',
  990000, 'PAID', FALSE, 'seed-idem-0001', now() - interval '1 day' + interval '15 minutes', now() - interval '1 day'),
-- Đơn đã thanh toán (Binh mua lớp Cohort -> đã trừ 2/5 chỗ)
 ('99999999-0000-0000-0000-000000000002', 'ORD-20261201-0002', 'aaaaaaaa-0000-0000-0000-000000000002',
  3500000, 'PAID', FALSE, 'seed-idem-0002', now() - interval '1 day' + interval '15 minutes', now() - interval '1 day'),
-- Đơn đã hết hạn
 ('99999999-0000-0000-0000-000000000003', 'ORD-20261130-0003', 'aaaaaaaa-0000-0000-0000-000000000003',
  499000, 'EXPIRED', FALSE, 'seed-idem-0003', now() - interval '2 day', now() - interval '2 day' - interval '15 minutes')
ON CONFLICT DO NOTHING;

INSERT INTO order_items (order_id, course_id, course_title_snapshot, price_snapshot) VALUES
 ('99999999-0000-0000-0000-000000000001', 'cccccccc-0000-0000-0000-000000000001', 'Java Core từ Zero đến Hero', 990000),
 ('99999999-0000-0000-0000-000000000002', 'cccccccc-0000-0000-0000-000000000002', 'Spring Cloud Microservices (Lớp Cohort)', 3500000),
 ('99999999-0000-0000-0000-000000000003', 'cccccccc-0000-0000-0000-000000000003', 'PostgreSQL Tuning - Flash Sale', 499000);

INSERT INTO payment_transactions (order_id, gateway, gateway_txn_id, amount, status, raw_webhook_payload) VALUES
 ('99999999-0000-0000-0000-000000000001', 'VNPAY', 'VNP-SEED-0001', 990000,  'SUCCESS', '{"seed":true}'),
 ('99999999-0000-0000-0000-000000000002', 'VNPAY', 'VNP-SEED-0002', 3500000, 'SUCCESS', '{"seed":true}')
ON CONFLICT DO NOTHING;

-- =====================================================================
-- 3. ENROLLMENT_DB
-- =====================================================================
\connect enrollment_db

CREATE TABLE IF NOT EXISTS enrollments (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id          UUID          NOT NULL,                        -- logical ref
    course_id        UUID          NOT NULL,                        -- logical ref
    order_id         UUID,                                          -- logical ref
    status           VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'REVOKED')),
    progress_percent NUMERIC(5, 2) NOT NULL DEFAULT 0 CHECK (progress_percent BETWEEN 0 AND 100),
    enrolled_at      TIMESTAMP     NOT NULL DEFAULT now(),
    completed_at     TIMESTAMP,
    last_accessed_at TIMESTAMP,
    CONSTRAINT uq_enrollment_user_course UNIQUE (user_id, course_id)
);

CREATE TABLE IF NOT EXISTS lesson_progress (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    enrollment_id   UUID      NOT NULL REFERENCES enrollments (id) ON DELETE CASCADE,
    lesson_id       UUID      NOT NULL,                             -- logical ref
    last_watched_sec INT      NOT NULL DEFAULT 0,
    is_completed    BOOLEAN   NOT NULL DEFAULT FALSE,
    completed_at    TIMESTAMP,
    updated_at      TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT uq_progress_enrollment_lesson UNIQUE (enrollment_id, lesson_id)
);

-- Bản sao cục bộ số bài học & thời lượng của khóa học (đồng bộ qua Kafka course.updated)
CREATE TABLE IF NOT EXISTS course_stats (
    course_id     UUID PRIMARY KEY,
    total_lessons INT       NOT NULL DEFAULT 0,
    updated_at    TIMESTAMP NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS processed_events (
    event_id     UUID PRIMARY KEY,
    event_type   VARCHAR(100) NOT NULL,
    processed_at TIMESTAMP    NOT NULL DEFAULT now()
);

-- ---- Dữ liệu mẫu ----
INSERT INTO course_stats (course_id, total_lessons) VALUES
 ('cccccccc-0000-0000-0000-000000000001', 4),
 ('cccccccc-0000-0000-0000-000000000002', 2),
 ('cccccccc-0000-0000-0000-000000000003', 1)
ON CONFLICT DO NOTHING;

INSERT INTO enrollments (id, user_id, course_id, order_id, status, progress_percent, enrolled_at, last_accessed_at) VALUES
 ('88888888-0000-0000-0000-000000000001', 'aaaaaaaa-0000-0000-0000-000000000001',
  'cccccccc-0000-0000-0000-000000000001', '99999999-0000-0000-0000-000000000001', 'ACTIVE', 50.00, now() - interval '1 day', now()),
 ('88888888-0000-0000-0000-000000000002', 'aaaaaaaa-0000-0000-0000-000000000002',
  'cccccccc-0000-0000-0000-000000000002', '99999999-0000-0000-0000-000000000002', 'ACTIVE', 0.00, now() - interval '1 day', NULL)
ON CONFLICT DO NOTHING;

INSERT INTO lesson_progress (enrollment_id, lesson_id, last_watched_sec, is_completed, completed_at) VALUES
 ('88888888-0000-0000-0000-000000000001', 'ffffffff-0000-0000-0001-000000000001', 600, TRUE,  now() - interval '20 hours'),
 ('88888888-0000-0000-0000-000000000001', 'ffffffff-0000-0000-0001-000000000002', 900, TRUE,  now() - interval '19 hours')
ON CONFLICT DO NOTHING;
