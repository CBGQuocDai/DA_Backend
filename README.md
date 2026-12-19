# DA Backend — Đồ án tốt nghiệp

Backend cho nền tảng sách nói: quản trị viên tải sách PDF lên, hệ thống OCR tách chương, sinh audio bằng TTS; khách hàng mua sách, nghe/đọc theo chương, lưu tiến độ, đánh giá và hỏi đáp nội dung chương với AI.

## Công nghệ

- Java 21, Spring Boot 4 (Web MVC, Data JPA, Security, Validation, Actuator)
- PostgreSQL, Redis (cache, blacklist JWT), RabbitMQ (hàng đợi TTS)
- Google Cloud: Cloud Storage (file), Document AI (OCR), Gemini qua Spring AI (chat theo chương)
- PDFBox (xử lý/xuất PDF), JAVE (chuyển đổi audio), Apache Tika (nhận diện loại file)
- JWT (jjwt), MapStruct, Lombok
- SePay (thanh toán QR qua webhook)

## Kiến trúc

Mã nguồn tổ chức theo kiến trúc phân lớp (clean / hexagonal) trong `src/main/java/com/backend`:

| Lớp | Nội dung |
|---|---|
| `presentation` | Controller REST, DTO đầu vào/ra, SSE, xử lý lỗi chung (`advice`) |
| `application` | Service nghiệp vụ, mapper, và các **port** (`adapter/*`) mà lớp hạ tầng hiện thực |
| `domain` | Model, value object, exception, domain service |
| `infrastructure` | Hiện thực port: JPA (`persistence`), GCS, Document AI, Gemini, RabbitMQ, Redis, PDFBox, SePay, bảo mật JWT |

### Luồng xử lý chính

1. **Tải sách**: admin upload PDF lên GCS (qua signed URL) → chạy OCR nền bằng Document AI → tách chương, lưu nội dung chương dạng JSON.
2. **Sinh audio**: backend đẩy job vào exchange RabbitMQ (`tts.jobs`) → `tts-worker` (Python, GPU) sinh audio, upload GCS → trả kết quả về `tts.results` → `AudioResultListener` cập nhật chương. Hủy job qua fanout exchange `tts.cancel`; kết quả lỗi đi vào `tts.results.dlq`.
3. **Thanh toán**: tạo đơn → SePay sinh QR → SePay gọi webhook `POST /payments/sepay/webhook` → cấp quyền sở hữu sách cho khách hàng.
4. **Thông báo realtime**: admin nhận sự kiện qua SSE tại `GET /admin/events`.

## Cấu trúc thư mục

```
src/main/java/com/backend/   Mã nguồn Spring Boot
src/main/resources/          Cấu hình (application.yaml, application-dev.yaml), font NotoSans cho PDF
tts-worker/                  Worker TTS (Python, OmniVoice) — xem tts-worker/README.md
tools/compress-images/       Script nén lại ảnh đã upload — xem README bên trong
docs/sql/                    Script SQL migration chạy thủ công
docs/postman/                Postman collection
.github/workflows/ci.yml     CI/CD
```

## Yêu cầu

- JDK 21 (hoặc dùng `./mvnw` kèm theo)
- PostgreSQL, Redis, RabbitMQ
- Project GCP có bucket Cloud Storage, processor Document AI và file credential service account
- API key Gemini

## Cấu hình

Ứng dụng đọc cấu hình từ biến môi trường (profile mặc định: `dev`). Sao chép file mẫu rồi điền giá trị:

```bash
cp .env.example .env
```

| Biến | Ý nghĩa |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Kết nối PostgreSQL (JDBC URL) |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` | Redis (mặc định `localhost:6379`) |
| `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD` | RabbitMQ (mặc định `localhost:5672`, `guest`) |
| `JWT_SECRET`, `JWT_EXPIRATION`, `JWT_ISSUER` | Ký JWT; `JWT_EXPIRATION` tính bằng ms (mặc định 86400000) |
| `CORS_ALLOWED_ORIGINS` | Danh sách origin, cách nhau bằng dấu phẩy |
| `GCP_PROJECT_ID`, `GCS_BUCKET`, `GOOGLE_APPLICATION_CREDENTIALS` | GCP project, bucket và đường dẫn file credential |
| `GCP_DOCUMENT_AI_LOCATION`, `GCP_DOCUMENT_AI_PROCESSOR_ID` | Processor Document AI dùng cho OCR |
| `GEMINI_API_KEY`, `GEMINI_MODEL` | Gemini cho chat theo chương (model mặc định `gemini-3.5-flash-lite`) |
| `SEPAY_WEBHOOK_SECRET` | Secret xác thực webhook SePay |
| `PORT` | Cổng HTTP (mặc định 8080) |

> Spring Boot không tự đọc `.env`. Hãy export trước khi chạy (`set -a; source .env; set +a`) hoặc nạp qua IDE / Docker `--env-file`.

### Cơ sở dữ liệu

Hibernate chạy với `ddl-auto: validate`, nên schema phải có sẵn và khớp với entity. Không có công cụ migration tự động: các thay đổi schema được ghi trong `docs/sql/` và **phải chạy thủ công** trên từng môi trường trước khi deploy bản backend tương ứng, nếu không ứng dụng sẽ không khởi động được.

## Chạy local

```bash
set -a; source .env; set +a
./mvnw spring-boot:run
```

API phục vụ dưới context path `/api`, ví dụ `http://localhost:8083/api/books`. Health check: `GET /api/health`.

### Docker

```bash
docker build -t da-backend .
docker run --rm -p 8083:8083 --env-file .env \
  -v $PWD/gcloud.json:/secrets/gcp.json:ro \
  -e GOOGLE_APPLICATION_CREDENTIALS=/secrets/gcp.json \
  da-backend
```

Để sinh audio cần chạy thêm `tts-worker` kết nối cùng RabbitMQ.

## API

Nhóm endpoint chính (đều nằm dưới `/api`):

| Prefix | Chức năng |
|---|---|
| `/admin` | Đăng nhập admin, thống kê, SSE sự kiện |
| `/auth` | Đăng xuất, đổi mật khẩu |
| `/customer` | Đăng ký/đăng nhập, hồ sơ, sách đã mua, gợi ý sách, chat AI theo chương |
| `/customer/books/{bookId}` | Tiến độ nghe |
| `/books` | Sách: danh mục, bestseller, chi tiết, sách liên quan, CRUD và publish (admin) |
| `/books/{bookId}/chapters` | Chương: nội dung, file đính kèm (PDF), audio, gộp chương |
| `/authors`, `/categories` | Tác giả, thể loại |
| `/book-favorite` | Sách yêu thích |
| `/reviews` | Đánh giá sách |
| `/payments` | Tạo và kiểm tra thanh toán; webhook SePay |
| `/uploads` | Lấy signed URL để upload lên GCS |
| `/voice` | Quản lý giọng đọc TTS |

Xác thực bằng header `Authorization: Bearer <token>`. Chi tiết request/response xem Postman collection trong `docs/postman/`.

## Kiểm thử

```bash
./mvnw verify
```

## CI/CD

`.github/workflows/ci.yml` chạy khi push/PR vào `main`:

1. **test**: `mvn verify`, lưu báo cáo surefire.
2. **build-push** (không chạy với PR): đăng nhập GCP bằng Workload Identity Federation, build image và đẩy lên Artifact Registry với tag `<sha>-<timestamp>` và `latest`, sau đó gọi webhook Flux để triển khai.
