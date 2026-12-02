# 01. Tài liệu Tổng quan Kiến trúc (Phiên bản Tinh gọn: 3 Core Services)

## 1. Executive Summary

Hệ thống Backend **Khóa học Trực tuyến (E-Learning Platform)** được thiết kế tinh gọn theo kiến trúc **Microservices** (tối ưu cho hệ sinh thái **Spring Boot / Spring Cloud**), tập trung vào **3 module nghiệp vụ cốt lõi nhất** kết hợp với hạ tầng chuẩn sản xuất:
- **Service Discovery:** Netflix **Eureka Server**
- **API Gateway:** Spring Cloud Gateway (Dynamic Routing qua Eureka, Rate Limiting, JWT Auth)
- **Database:** **PostgreSQL** (mô hình Database-per-Service)
- **Caching & Concurrency Control:** **Redis** (Cache-Aside + **Xử lý Giữ chỗ / Distributed Lock** chống overselling)
- **Event-Driven Communication:** **Apache Kafka** (giao tiếp bất đồng bộ giữa các service)

---

## 2. Danh mục 3 Module Cốt lõi & Hạ tầng Hỗ trợ

### 2.1. Hạ tầng điều phối (Infrastructure Services)
| Service | Vai trò | Công nghệ |
| :--- | :--- | :--- |
| **`eureka-server`** | Service Registry & Discovery. Quản lý danh sách instance đang sống (heartbeat), hỗ trợ Client-side Load Balancing. | Spring Cloud Netflix Eureka |
| **`api-gateway`** | Điểm vào duy nhất cho Client. Định tuyến động (`lb://service-name`), kiểm tra JWT, Rate Limit với Redis. | Spring Cloud Gateway + Redis |

### 2.2. 3 Microservices Nghiệp vụ Cốt lõi (Core Business Services)

| STT | Tên Service | Trách nhiệm chính | Database | Vai trò của Redis & Kafka |
| :--- | :--- | :--- | :--- | :--- |
| **1** | **`course-service`** | Quản lý Khóa học, Chương (Section), Bài học (Lesson), Giá bán và **Giới hạn chỗ học (`max_seats`, `available_seats`)** đối với các khóa học/lớp học trực tuyến có giới hạn sĩ số. | PostgreSQL (`course_db`) | **Redis:** Cache danh sách & chi tiết khóa học (`Cache-Aside`); lưu bộ đếm chỗ trống & giữ chỗ tạm thời.<br>**Kafka:** Produce `course.updated`; Consume `order.paid` / `order.expired` để đồng bộ số chỗ thực tế. |
| **2** | **`order-service`** | Quản lý Đơn hàng, Thanh toán, Webhook từ cổng thanh toán và **Xử lý Giữ chỗ (Seat Reservation)** trong 15 phút khi học viên tiến hành thanh toán. | PostgreSQL (`order_db`) | **Redis:** Distributed Lock (`SET NX EX`) + Lua Script trừ chỗ nguyên tử (atomic) & TTL 15 phút giữ chỗ.<br>**Kafka:** Produce `order.created`, `order.paid`, `order.expired` (dùng Outbox Pattern). |
| **3** | **`enrollment-service`** | Quản lý Ghi danh (quyền truy cập khóa học), Lưu trữ & cập nhật tiến độ học tập (Lesson Progress, % hoàn thành). | PostgreSQL (`enrollment_db`) | **Redis:** Cache quyền truy cập (`enroll:user:course`); gom Heartbeat tiến độ học trước khi flush xuống PostgreSQL.<br>**Kafka:** Consume `order.paid` để tự động ghi danh; Produce `enrollment.created`. |

---

## 3. Chiến lược Sử dụng Redis (Caching & Xử lý Giữ chỗ)

1. **Tối ưu Cache (Cache-Aside Pattern):**
   - `course:detail:{courseId}` (TTL 30 phút): Giảm 80-90% tải đọc trực tiếp vào `course_db`. Khi giảng viên cập nhật khóa học, xóa cache (Cache Eviction).
   - `enrollment:access:{userId}:{courseId}` (TTL 1 giờ): Kiểm tra nhanh quyền vào học mà không cần query PostgreSQL.
2. **Xử lý Giữ chỗ (Seat Reservation) chống Overselling:**
   - Áp dụng cho các khóa học có giới hạn số lượng học viên (ví dụ: khóa học Live/Cohort chỉ nhận 50 học viên, hoặc chương trình Flash Sale giới hạn 100 suất ưu đãi).
   - Dùng **Redis Lua Script** để kiểm tra và trừ `course:seats:{courseId}` một cách nguyên tử (Atomic), kết hợp tạo key giữ chỗ `seat:hold:{orderId}` có **TTL = 15 phút**.
   - Nếu học viên thanh toán thành công trong 15 phút -> Xác nhận giữ chỗ (chốt vào PostgreSQL).
   - Nếu quá 15 phút không thanh toán -> Hủy đơn, hoàn lại số chỗ trên Redis (`INCR`) và bắn sự kiện `order.expired` qua Kafka.

---

## 4. Chiến lược Giao tiếp với Apache Kafka

- Mọi luồng cập nhật trạng thái liên service (Thanh toán -> Ghi danh, Hết hạn đơn -> Nhả chỗ, Ghi danh -> Cập nhật sĩ số khóa học) đều đi qua **Kafka Topics** để đảm bảo tính lỏng lẻo (Loose Coupling) và khả năng chịu lỗi (Fault Tolerance).
- Áp dụng **Idempotent Consumer** (lưu `event_id` đã xử lý) và **Dead Letter Queue (DLQ)** cho các message lỗi sau khi retry.
