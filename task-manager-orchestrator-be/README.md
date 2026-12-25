# task-manager

Backend MVP (Spring Boot Modular Monolith) cho **Hệ thống quản lý công việc nhóm và theo dõi đóng góp**.

> **Lưu ý phạm vi MVP:** Chưa tích hợp Blockchain, smart contract, ví Web3/MetaMask, SIWE, IPFS/Pinata, snapshot hay xác minh commitment. Lịch sử hoạt động (`AuditEvent`) được lưu trong PostgreSQL; tệp đính kèm lưu cục bộ qua interface `StorageService`.

## Công nghệ (các phiên bản cụ thể là đề xuất cho MVP)
- **Java 21** (mã nguồn target 21)
- **Spring Boot 3.4.3** (Web, Data JPA, Security Resource Server/JWT, Validation, Actuator)
- **Maven 3.9+**
- **Flyway** (`src/main/resources/db/migration/V1__init.sql` tạo schema MVP)
- **PostgreSQL 16** (Docker Compose)

## Tài liệu thiết kế
- [docs/requirements-mvp.md](docs/requirements-mvp.md)
- [docs/erd-mvp.md](docs/erd-mvp.md)
- [docs/api-spec.md](docs/api-spec.md)
- Quy ước phát triển cho thành viên & AI agent: [AGENTS.md](AGENTS.md)

## Cách chạy cục bộ
1. Sao chép `.env.example` thành `.env`, tạo JWT secret mới (ít nhất 32 byte), rồi nạp biến môi trường cho ứng dụng:
   ```bash
   cp .env.example .env
   # Thay JWT_SECRET bằng kết quả: openssl rand -base64 48
   set -a && source .env && set +a
   ```
2. Khởi động PostgreSQL bằng Docker Compose:
   ```powershell
   docker compose up -d postgres
   ```
3. Build và chạy backend:
   ```powershell
   mvn clean package -DskipTests
   mvn spring-boot:run
   ```
4. Hoặc chạy cả Postgres + BE bằng profile `full`:
   ```powershell
   docker compose --profile full up --build
   ```

> **Ghi chú:** Backend được phát triển trực tiếp trên nhánh `develop` theo quy ước nhóm. Migration `V1__init.sql` tạo schema MVP; Hibernate DDL vẫn để `none`, Flyway là nguồn quản lý schema. Cấu hình JWT bắt buộc có secret riêng tối thiểu 32 byte trong `.env`; không sử dụng secret mẫu ở môi trường chia sẻ/production. Docker Compose tự nạp `.env`; khi chạy Maven trực tiếp, cần export các biến như bước 1.

## Auth & User MVP hiện có
- `POST /api/v1/auth/register` — đăng ký, chuẩn hóa email, BCrypt password.
- `POST /api/v1/auth/login` — đăng nhập bằng email hoặc username, trả JWT bearer.
- `POST /api/v1/auth/logout` — stateless; client xóa token.
- `GET/PATCH/DELETE /api/v1/users/me` — xem/sửa hồ sơ và vô hiệu hóa tài khoản.
- `POST /api/v1/users/me/change-password` — đổi mật khẩu.
- Tất cả API khác yêu cầu bearer JWT; JWT của tài khoản đã vô hiệu hóa bị từ chối.
