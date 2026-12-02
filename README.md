# E-Learning Microservices (Spring Boot 4 · JDK 17 · Gradle · PostgreSQL · Redis · Kafka · Eureka)

| Service | Port | DB | Ghi chú |
|---|---|---|---|
| eureka-server | 8761 | – | Service Registry |
| api-gateway | 8080 | – | Spring Cloud Gateway, route `lb://` |
| course-service | 8081 | course_db | Khóa học, cache-aside Redis, bộ đếm chỗ |
| order-service | 8082 | order_db | Đơn hàng, **giữ chỗ Redis 15'**, Outbox → Kafka |
| enrollment-service | 8083 | enrollment_db | Ghi danh (Kafka), tiến độ (Redis write-behind) |

Tài liệu thiết kế: [docs/](docs/). Script DB + dữ liệu mẫu: [sql/init.sql](sql/init.sql).

## Chạy toàn bộ bằng Docker
```bash
docker compose up -d --build
```
Mỗi service có `Dockerfile` multi-stage riêng (build bằng `gradle:8.14.3-jdk17`, chạy `eclipse-temurin:17-jre`).

## Chạy local (dev)
```bash
docker compose up -d postgres redis kafka eureka-server    # hạ tầng
cd course-service && gradle bootRun                        # (hoặc ./gradlew nếu đã tạo wrapper)
```
Tạo wrapper cho từng service (1 lần): `gradle wrapper --gradle-version 8.14.3`.

## Kịch bản test nhanh (qua Gateway :8080)
UUID mẫu: học viên An `aaaaaaaa-0000-0000-0000-000000000001`, Dung (giảng viên) `bbbbbbbb-...-0001`.
```bash
# 1. Xem khóa học (cache Redis)
curl localhost:8080/api/v1/courses
curl localhost:8080/api/v1/courses/cccccccc-0000-0000-0000-000000000003

# 2. Đặt mua khóa Flash Sale còn 1 chỗ -> giữ chỗ 15'
curl -X POST localhost:8080/api/v1/orders -H "Content-Type: application/json" \
  -H "X-User-Id: aaaaaaaa-0000-0000-0000-000000000003" \
  -d '{"courseId":"cccccccc-0000-0000-0000-000000000003","idempotencyKey":"k-1"}'
#   -> người thứ 2 đặt cùng khóa nhận 409 "Khóa học đã hết chỗ"

# 3. Giả lập cổng thanh toán gọi webhook (thay orderCode & amount)
curl -X POST localhost:8080/api/v1/payments/webhook -H "Content-Type: application/json" \
  -H "X-Webhook-Secret: dev-secret" \
  -d '{"orderCode":"ORD-...","gatewayTxnId":"TXN-1","status":"SUCCESS","amount":499000,"gateway":"VNPAY"}'

# 4. Kafka order.paid -> tự ghi danh
curl localhost:8080/api/v1/enrollments/me -H "X-User-Id: aaaaaaaa-0000-0000-0000-000000000003"

# 5. Heartbeat tiến độ / hoàn thành bài
curl -X POST localhost:8080/api/v1/progress/heartbeat -H "Content-Type: application/json" \
  -H "X-User-Id: aaaaaaaa-0000-0000-0000-000000000001" \
  -d '{"courseId":"cccccccc-0000-0000-0000-000000000001","lessonId":"ffffffff-0000-0000-0001-000000000003","watchedSec":300}'
curl -X POST localhost:8080/api/v1/progress/complete -H "Content-Type: application/json" \
  -H "X-User-Id: aaaaaaaa-0000-0000-0000-000000000001" \
  -d '{"courseId":"cccccccc-0000-0000-0000-000000000001","lessonId":"ffffffff-0000-0000-0001-000000000003"}'
```
Đơn không thanh toán sau 15 phút sẽ được job chuyển `EXPIRED`, chỗ được hoàn lại trên Redis và phát `order.expired`.

## Lưu ý
- `X-User-Id` là header giả lập danh tính (chưa có Identity service). Production: Gateway xác thực JWT, xóa header do client gửi và tự gán.
- Cổng thanh toán đang được mô phỏng bằng webhook có `X-Webhook-Secret`.
