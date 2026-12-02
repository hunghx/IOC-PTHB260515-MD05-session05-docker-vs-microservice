# 02. Đặc tả SRS & Các Luồng Nghiệp vụ Chính (3 Core Services)

## 1. Sơ đồ Use Case Tổng thể (Tinh gọn cho 3 Module)

```mermaid
flowchart LR
    Guest(["Guest / Student"])
    Instructor(["Instructor / Admin"])

    subgraph CoreSystem["Hệ thống Khóa học Trực tuyến (3 Core Services)"]
        subgraph CourseSvc["course-service"]
            UC1["Xem danh sách & chi tiết khóa học (Redis Cache)"]
            UC2["Tạo/Cập nhật khóa học & Giới hạn chỗ (max_seats)"]
        end
        subgraph OrderSvc["order-service"]
            UC3["Đặt mua khóa học & Giữ chỗ 15 phút (Redis Lock)"]
            UC4["Thanh toán qua Payment Gateway"]
            UC5["Tự động hủy đơn & Nhả chỗ khi quá hạn"]
        end
        subgraph EnrollSvc["enrollment-service"]
            UC6["Tự động ghi danh sau thanh toán (Kafka)"]
            UC7["Vào học & Lưu tiến độ bài giảng"]
        end
    end

    Guest --> UC1
    Guest --> UC3
    Guest --> UC4
    Guest --> UC7
    Instructor --> UC2
    UC4 -.->|"Kafka: order.paid"| UC6
    UC3 -.->|"Quá 15 phút"| UC5
```

---

## 2. Sequence Diagram 1: Xem Khóa học với Redis Cache-Aside (`course-service`)

```mermaid
sequenceDiagram
    autonumber
    actor Student
    participant GW as API Gateway
    participant Course as course-service
    participant Redis as Redis Cache
    participant DB as PostgreSQL (course_db)

    Student->>GW: GET /api/v1/courses/{courseId}
    GW->>Course: Forward (Load-balanced via Eureka)
    Course->>Redis: GET course:detail:{courseId}
    
    alt Cache HIT
        Redis-->>Course: JSON Course Detail + Available Seats
        Course-->>Student: 200 OK (Latency < 20ms)
    else Cache MISS
        Course->>DB: SELECT course, sections, lessons WHERE id = courseId
        DB-->>Course: Course Data
        Course->>Redis: SETEX course:detail:{courseId} 1800 (JSON)
        Course-->>Student: 200 OK
    end
```

---

## 3. Sequence Diagram 2: Đặt mua, Giữ chỗ (Redis) & Ghi danh tự động (Kafka)

Luồng này giải quyết bài toán **Concurrency / Overselling** khi nhiều học viên cùng đăng ký một khóa học có giới hạn số chỗ (`max_seats`).

```mermaid
sequenceDiagram
    autonumber
    actor Student
    participant GW as API Gateway
    participant Order as order-service
    participant Course as course-service
    participant Redis as Redis (Seat Lock & TTL)
    participant PG as Payment Gateway
    participant Kafka as Apache Kafka
    participant Enroll as enrollment-service

    Student->>GW: POST /api/v1/orders {courseId, idempotencyKey}
    GW->>Order: Forward request
    Order->>Course: GET /internal/courses/{courseId}/pricing (via Eureka/Feign)
    Course-->>Order: {price, hasSeatLimit, availableSeats}

    rect rgb(255, 243, 224)
        Note over Order, Redis: Xử lý Giữ chỗ nguyên tử (Atomic Seat Reservation)
        Order->>Redis: EVAL Lua Script (Kiểm tra course:seats:{courseId} > 0 -> DECR & SETEX seat:hold:{orderId} 900s)
        alt Hết chỗ (availableSeats == 0)
            Redis-->>Order: 0 (OUT_OF_SEATS)
            Order-->>Student: 409 Conflict ("Khóa học đã hết chỗ")
        else Giữ chỗ thành công
            Redis-->>Order: 1 (RESERVED)
        end
    end

    Order->>Order: Lưu Order (status = PENDING, expires_at = now + 15m) vào order_db
    Order->>PG: Tạo Payment Link
    PG-->>Order: paymentUrl
    Order-->>Student: 201 Created {orderId, paymentUrl, expiresAt}

    Student->>PG: Thanh toán thành công
    PG-->>Order: Webhook POST /webhooks/payment (SUCCESS)
    Order->>Order: Transaction: Update Order = PAID + Insert OutboxEvent(order.paid)
    Order->>Redis: DEL seat:hold:{orderId} (Chốt chỗ thành công)
    Order-->>PG: 200 OK

    Order->>Kafka: Publish Topic: order.paid {eventId, orderId, userId, courseId}

    par Kafka Fan-out Consumers
        Kafka->>Enroll: Consume order.paid
        Enroll->>Enroll: Check eventId (Idempotency) -> Tạo Enrollment (ACTIVE) trong enrollment_db
        Enroll->>Redis: SETEX enrollment:access:{userId}:{courseId} 3600 "ACTIVE"
    and
        Kafka->>Course: Consume order.paid
        Course->>Course: Cập nhật available_seats = available_seats - 1 trong course_db
        Course->>Redis: DEL course:detail:{courseId} (Evict cache)
    end
```

---

## 4. Sequence Diagram 3: Xử lý Hết hạn Giữ chỗ (Seat Release)

Khi học viên tạo đơn hàng nhưng không thanh toán trong vòng **15 phút**, hệ thống tự động hủy đơn và trả lại chỗ cho người khác.

```mermaid
sequenceDiagram
    autonumber
    participant Scheduler as Order Expiration Job (order-service)
    participant OrderDB as PostgreSQL (order_db)
    participant Redis as Redis
    participant Kafka as Apache Kafka
    participant Course as course-service

    loop Chạy mỗi 1 phút
        Scheduler->>OrderDB: SELECT orders WHERE status = 'PENDING' AND expires_at < NOW()
        OrderDB-->>Scheduler: Danh sách đơn hàng quá hạn
        loop Với mỗi đơn hàng quá hạn
            Scheduler->>OrderDB: Update status = 'EXPIRED'
            Scheduler->>Redis: INCR course:seats:{courseId} & DEL seat:hold:{orderId}
            Scheduler->>Kafka: Publish Topic: order.expired {orderId, courseId}
        end
    end

    Kafka->>Course: Consume order.expired
    Course->>Redis: DEL course:detail:{courseId} (Đồng bộ lại cache nếu cần)
```

---

## 5. Sequence Diagram 4: Học Bài giảng & Tracking Tiến độ (`enrollment-service`)

```mermaid
sequenceDiagram
    autonumber
    actor Student
    participant Enroll as enrollment-service
    participant Redis as Redis
    participant EnrollDB as PostgreSQL (enrollment_db)

    Student->>Enroll: GET /api/v1/enrollments/check?courseId={id}
    Enroll->>Redis: GET enrollment:access:{userId}:{courseId}
    alt Cache HIT
        Redis-->>Enroll: "ACTIVE"
    else Cache MISS
        Enroll->>EnrollDB: SELECT status FROM enrollments WHERE user_id=? AND course_id=?
        EnrollDB-->>Enroll: ACTIVE
        Enroll->>Redis: SETEX enrollment:access:{userId}:{courseId} 3600 "ACTIVE"
    end
    Enroll-->>Student: 200 OK (Cho phép vào học)

    loop Mỗi 15 giây khi đang xem video
        Student->>Enroll: POST /api/v1/progress/heartbeat {lessonId, watchedSec}
        Enroll->>Redis: HSET progress:buffer:{enrollmentId} {lessonId} {watchedSec}
        Enroll-->>Student: 202 Accepted
    end

    Note over Enroll, EnrollDB: Batch Worker chạy mỗi 1 phút flush từ Redis -> PostgreSQL
    Enroll->>Redis: Đọc và xóa dữ liệu trong progress:buffer:*
    Enroll->>EnrollDB: Bulk Upsert lesson_progress & Cập nhật progress_percent
```
