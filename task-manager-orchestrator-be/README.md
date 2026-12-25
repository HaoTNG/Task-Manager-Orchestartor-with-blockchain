# task-manager

Backend MVP (Spring Boot Modular Monolith) cho **Hệ thống quản lý công việc nhóm và theo dõi đóng góp**.

> **Lưu ý phạm vi MVP:** Chưa tích hợp Blockchain, smart contract, ví Web3/MetaMask, SIWE, IPFS/Pinata, snapshot hay xác minh commitment. Lịch sử hoạt động (`AuditEvent`) được lưu trong PostgreSQL; tệp đính kèm lưu cục bộ qua interface `StorageService`.

## Công nghệ (các phiên bản cụ thể là đề xuất cho MVP)
- **Java 21** (mã nguồn target 21)
- **Spring Boot 3.4.3** (Web, Data JPA, Security, Validation, Actuator)
- **Maven 3.9+**
- **Flyway** (thư mục `src/main/resources/db/migration/` hiện chỉ có `.gitkeep`, chưa tạo migration)
- **PostgreSQL 16** (Docker Compose)

## Tài liệu thiết kế
- [docs/requirements-mvp.md](docs/requirements-mvp.md)
- [docs/erd-mvp.md](docs/erd-mvp.md)
- [docs/api-spec.md](docs/api-spec.md)
- Quy ước phát triển cho thành viên & AI agent: [AGENTS.md](AGENTS.md)

## Cách chạy cục bộ
1. Sao chép `.env.example` thành `.env` và chỉnh nếu cần:
   ```powershell
   Copy-Item .env.example .env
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

> **Ghi chú:** Backend đang được triển khai theo từng lát cắt trên feature branch. Migration `V1__init.sql` tạo schema MVP; Hibernate DDL vẫn để `none`, Flyway là nguồn quản lý schema. Các endpoint nghiệp vụ sẽ được bổ sung theo module và đặc tả MVP.
