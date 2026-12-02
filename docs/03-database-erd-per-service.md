# 03. Thiết kế Lược đồ Quan hệ Thực thể (ERD) — PostgreSQL cho 3 Core Services

> [!IMPORTANT]
> **Kiến trúc Dữ liệu:**
> - **100% PostgreSQL** theo mô hình **Database-per-Service** (`course_db`, `order_db`, `enrollment_db`).
> - Không có Foreign Key vật lý giữa các database khác nhau (chỉ tham chiếu logic bằng `UUID`).
> - Kết hợp **Redis** cho Caching, Distributed Lock (Giữ chỗ) và Write-Behind Buffer.

---

## 1. Course Service (`course_db` - PostgreSQL)

Quản lý khóa học, chương, bài học và quản lý sĩ số (`max_seats`, `available_seats`) cho các khóa học giới hạn chỗ.

```mermaid
erDiagram
    CATEGORIES ||--o{ COURSES : classifies
    COURSES ||--o{ SECTIONS : contains
    SECTIONS ||--o{ LESSONS : contains

    CATEGORIES {
        uuid id PK
        varchar name
        varchar slug UK
        int display_order
    }

    COURSES {
        uuid id PK
        uuid instructor_id "Logical Ref (User ID)"
        uuid category_id FK
        varchar title
        varchar slug UK
        text description
        decimal price "NUMERIC(12,2)"
        decimal discount_price "NUMERIC(12,2)"
        boolean has_seat_limit "true nếu khóa học giới hạn chỗ"
        int max_seats "Tổng số chỗ tối đa (Nullable)"
        int available_seats "Số chỗ còn lại thực tế"
        varchar status "DRAFT, PUBLISHED, ARCHIVED"
        int version "Optimistic Locking"
        timestamp created_at
        timestamp updated_at
    }

    SECTIONS {
        uuid id PK
        uuid course_id FK
        varchar title
        int sort_order
    }

    LESSONS {
        uuid id PK
        uuid section_id FK
        varchar title
        varchar type "VIDEO, ARTICLE, RESOURCE"
        varchar video_url "HLS / CDN URL"
        int duration_sec
        boolean is_preview
        int sort_order
    }

    PROCESSED_EVENTS {
        uuid event_id PK "Chống xử lý trùng Kafka Event"
        varchar event_type
        timestamp processed_at
    }
```

**PostgreSQL Indexes đề xuất:**
- `UNIQUE INDEX idx_courses_slug ON courses(slug)`
- `INDEX idx_courses_category_status ON courses(category_id, status)`
- `INDEX idx_sections_course_order ON sections(course_id, sort_order)`
- `INDEX idx_lessons_section_order ON lessons(section_id, sort_order)`

---

## 2. Order Service (`order_db` - PostgreSQL)

Quản lý đơn hàng, trạng thái giữ chỗ, giao dịch thanh toán và bảng `outbox_events` để đẩy sự kiện lên Kafka an toàn.

```mermaid
erDiagram
    ORDERS ||--|{ ORDER_ITEMS : contains
    ORDERS ||--o{ PAYMENT_TRANSACTIONS : paid_by

    ORDERS {
        uuid id PK
        varchar order_code UK "ORD-20261202-0001"
        uuid user_id "Logical Ref (User ID)"
        decimal total_amount "NUMERIC(12,2)"
        varchar currency "VND"
        varchar status "PENDING, PAID, EXPIRED, CANCELLED, REFUNDED"
        boolean seat_reserved "true nếu đang giữ chỗ trên Redis"
        varchar idempotency_key UK "Chống tạo đơn trùng"
        timestamp expires_at "Thời điểm hết hạn giữ chỗ (+15 phút)"
        timestamp created_at
        timestamp updated_at
    }

    ORDER_ITEMS {
        uuid id PK
        uuid order_id FK
        uuid course_id "Logical Ref -> course_db.courses"
        varchar course_title_snapshot
        decimal price_snapshot
    }

    PAYMENT_TRANSACTIONS {
        uuid id PK
        uuid order_id FK
        varchar gateway "VNPAY, MOMO, STRIPE"
        varchar gateway_txn_id UK
        decimal amount
        varchar status "INITIATED, SUCCESS, FAILED"
        jsonb raw_webhook_payload
        timestamp created_at
    }

    OUTBOX_EVENTS {
        uuid id PK
        varchar aggregate_type "Order"
        uuid aggregate_id
        varchar topic "order.paid, order.expired"
        jsonb payload
        varchar status "PENDING, PUBLISHED, FAILED"
        timestamp created_at
        timestamp published_at
    }
```

**PostgreSQL Indexes đề xuất:**
- `UNIQUE INDEX idx_orders_idempotency ON orders(idempotency_key)`
- `INDEX idx_orders_pending_expires ON orders(expires_at) WHERE status = 'PENDING'` (Tối ưu job quét đơn hàng hết hạn giữ chỗ).
- `INDEX idx_outbox_pending ON outbox_events(created_at) WHERE status = 'PENDING'`

---

## 3. Enrollment Service (`enrollment_db` - PostgreSQL)

Quản lý quyền sở hữu khóa học sau khi thanh toán thành công và tiến độ học từng bài giảng.

```mermaid
erDiagram
    ENROLLMENTS ||--o{ LESSON_PROGRESS : tracks

    ENROLLMENTS {
        uuid id PK
        uuid user_id "Logical Ref (User ID)"
        uuid course_id "Logical Ref -> course_db.courses"
        uuid order_id "Logical Ref -> order_db.orders"
        varchar status "ACTIVE, REVOKED"
        decimal progress_percent "0.00 to 100.00"
        timestamp enrolled_at
        timestamp completed_at "Nullable"
        timestamp last_accessed_at
    }

    LESSON_PROGRESS {
        uuid id PK
        uuid enrollment_id FK
        uuid lesson_id "Logical Ref -> course_db.lessons"
        int last_watched_sec
        boolean is_completed
        timestamp completed_at
        timestamp updated_at
    }

    PROCESSED_EVENTS {
        uuid event_id PK "Chống ghi danh trùng từ Kafka"
        varchar event_type
        timestamp processed_at
    }
```

**PostgreSQL Indexes đề xuất:**
- `UNIQUE INDEX idx_enrollments_user_course ON enrollments(user_id, course_id)`
- `UNIQUE INDEX idx_lesson_progress_enroll_lesson ON lesson_progress(enrollment_id, lesson_id)`

---

## 4. Thiết kế Key-Value trên Redis (Cache & Giữ chỗ)

| Redis Key Pattern | Kiểu dữ liệu | TTL | Mục đích |
| :--- | :--- | :--- | :--- |
| `course:detail:{courseId}` | String (JSON) | 30 phút | Cache chi tiết khóa học & danh sách chương/bài học. |
| `course:seats:{courseId}` | String (Integer) | Không TTL (Sync từ DB) | Bộ đếm số chỗ trống khả dụng để trừ nguyên tử (Atomic DECR). |
| `seat:hold:{orderId}` | String (`courseId:userId`) | **15 phút** (900s) | Đánh dấu giữ chỗ tạm thời cho đơn hàng đang chờ thanh toán. |
| `enrollment:access:{userId}:{courseId}` | String (`ACTIVE`) | 1 giờ | Cache kiểm tra quyền vào học nhanh. |
| `progress:buffer:{enrollmentId}` | Hash (`lessonId -> sec`) | 5 phút | Gom các heartbeat xem video trước khi batch flush xuống PostgreSQL. |
