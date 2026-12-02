# 04. Mô hình Kiến trúc Hệ thống (3 Core Services + Eureka + Redis + PostgreSQL + Kafka)

## 1. Sơ đồ Kiến trúc Tổng thể (Full System Architecture Diagram)

```mermaid
flowchart TB
    subgraph ClientLayer["1. Client Layer"]
        Web["Web / Mobile Client"]
    end

    subgraph InfraLayer["2. Edge & Service Discovery Layer"]
        GW["API Gateway<br/>(Spring Cloud Gateway)<br/>Routing, JWT Auth, Rate Limit"]
        Eureka["Eureka Server<br/>(Service Registry & Discovery)<br/>Port: 8761"]
    end

    subgraph CoreServices["3. 3 Core Business Microservices"]
        Course["course-service<br/>- Quản lý Khóa học / Bài giảng<br/>- Quản lý Sĩ số (max_seats)<br/>- Cache-Aside"]
        Order["order-service<br/>- Tạo Đơn hàng & Thanh toán<br/>- Giữ chỗ 15p (Redis Lock)<br/>- Outbox Event Relay"]
        Enroll["enrollment-service<br/>- Ghi danh khóa học<br/>- Kiểm tra quyền học<br/>- Tracking tiến độ (Heartbeat)"]
    end

    subgraph CacheAndQueue["4. Caching, Locking & Event Bus"]
        Redis[("Redis Cluster<br/>- Course Detail Cache<br/>- Seat Reservation Lock (TTL 15m)<br/>- Enrollment Access Cache<br/>- Progress Heartbeat Buffer")]
        Kafka["Apache Kafka<br/>Topics:<br/>• order.paid<br/>• order.expired<br/>• course.updated<br/>• enrollment.created"]
    end

    subgraph DataLayer["5. Database Layer (PostgreSQL - Database per Service)"]
        DB_Course[("PostgreSQL<br/>course_db")]
        DB_Order[("PostgreSQL<br/>order_db")]
        DB_Enroll[("PostgreSQL<br/>enrollment_db")]
    end

    subgraph External["6. External Systems"]
        PG["Payment Gateway<br/>(VNPay / Momo / Stripe)"]
    end

    %% Client -> Gateway
    Web -->|"HTTPS / REST"| GW

    %% Service Registration & Discovery
    GW -.->|"Fetch Registry"| Eureka
    Course -.->|"Register & Heartbeat"| Eureka
    Order -.->|"Register & Heartbeat"| Eureka
    Enroll -.->|"Register & Heartbeat"| Eureka

    %% Gateway Routing (Load Balanced via Eureka)
    GW -->|"lb://course-service"| Course
    GW -->|"lb://order-service"| Order
    GW -->|"lb://enrollment-service"| Enroll

    %% Sync Inter-service (OpenFeign via Eureka)
    Order -.->|"OpenFeign: GET /internal/courses/{id}"| Course

    %% Redis Interactions
    GW -.->|"Rate Limit"| Redis
    Course <-->|"Cache Course & Seats"| Redis
    Order <-->|"Atomic Seat Lock (Lua + TTL)"| Redis
    Enroll <-->|"Access Cache & Progress Buffer"| Redis

    %% PostgreSQL Connections
    Course --> DB_Course
    Order --> DB_Order
    Enroll --> DB_Enroll

    %% Kafka Event-Driven Interactions
    Order -->|"Produce: order.paid, order.expired"| Kafka
    Course -->|"Produce: course.updated"| Kafka
    Enroll -->|"Produce: enrollment.created"| Kafka

    Kafka -->|"Consume: order.paid, order.expired"| Course
    Kafka -->|"Consume: order.paid"| Enroll

    %% Payment Gateway
    Order <-->|"Create Payment & Webhook"| PG
```

---

## 2. Ma trận Giao tiếp & Cấu hình Kỹ thuật

### 2.1. Giao tiếp Đồng bộ (Sync) qua Eureka & OpenFeign
- **API Gateway -> 3 Core Services:** Định tuyến động thông qua tên service đăng ký trên Eureka (`lb://course-service`, `lb://order-service`, `lb://enrollment-service`).
- **`order-service` -> `course-service`:** Gọi OpenFeign lấy thông tin giá (`price`, `discount_price`) và kiểm tra trạng thái `PUBLISHED` trước khi tạo đơn hàng. (Áp dụng **Resilience4j Circuit Breaker** để tránh lỗi dây chuyền).

### 2.2. Giao tiếp Bất đồng bộ (Async) qua Apache Kafka
| Kafka Topic | Producer | Consumer(s) | Payload chính | Mục đích |
| :--- | :--- | :--- | :--- | :--- |
| **`order.paid`** | `order-service` | `enrollment-service`<br>`course-service` | `{eventId, orderId, userId, courseId, paidAt}` | 1. `enrollment-service` tự động tạo bản ghi ghi danh (`ACTIVE`).<br>2. `course-service` trừ `available_seats` trong PostgreSQL và xóa cache. |
| **`order.expired`** | `order-service` | `course-service` | `{eventId, orderId, courseId, expiredAt}` | Thông báo đơn hàng hết hạn giữ chỗ 15 phút để đồng bộ lại trạng thái/cache khóa học. |
| **`course.updated`** | `course-service` | `enrollment-service` | `{eventId, courseId, totalLessons}` | Cập nhật lại tổng số bài học để tính chính xác `% progress` cho học viên. |
| **`enrollment.created`** | `enrollment-service` | *(Mở rộng sau: Notification)* | `{eventId, enrollmentId, userId, courseId}` | Sự kiện sẵn sàng để tích hợp gửi Email/Push khi mở rộng hệ thống. |

---

## 3. Quy hoạch Port Chuẩn (Local / Docker Compose)

| Component | Port mặc định | Ghi chú |
| :--- | :--- | :--- |
| `eureka-server` | `8761` | Dashboard: `http://localhost:8761` |
| `api-gateway` | `8080` | Điểm truy cập duy nhất cho Frontend |
| `course-service` | `8081` | Kết nối `course_db` (Postgres) + Redis + Kafka |
| `order-service` | `8082` | Kết nối `order_db` (Postgres) + Redis + Kafka |
| `enrollment-service` | `8083` | Kết nối `enrollment_db` (Postgres) + Redis + Kafka |
| `PostgreSQL` | `5432` | Chứa 3 database độc lập: `course_db`, `order_db`, `enrollment_db` |
| `Redis` | `6379` | Cache + Seat Reservation Lock |
| `Apache Kafka` | `9092` | Event Broker (KRaft mode, không cần Zookeeper) |
