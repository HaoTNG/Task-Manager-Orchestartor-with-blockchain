# AGENTS.md — `task-manager-orchestrator-be`

## 1. Phạm vi MVP (ưu tiên cao hơn đề cương)
- **CÓ trong MVP:**
  - Xác thực bằng email hoặc username + mật khẩu (Bcrypt) + JWT.
  - Xóa tài khoản = **vô hiệu hóa (soft-delete)** (`is_active = false`, `deactivated_at`), **không** xóa cứng dữ liệu.
  - Quản lý dự án, thành viên (`LEADER` / `MEMBER` theo từng dự án), liên kết mời hoặc thêm trực tiếp.
  - Quản lý công việc (Kanban/List), phân công 1 hoặc nhiều người, sub-task, tự nhận việc từ Backlog (xử lý xung đột đồng thời), bình luận, nhãn (Labels), nộp bài, phê duyệt/từ chối.
  - `email` là **UNIQUE**; `deadline` và `story_point` cho phép **NULL**.
  - `Attachment` gắn với `task` (tệp tham khảo) **hoặc** `submission` (bài nộp) — hai FK nullable loại trừ nhau.
  - Tệp đính kèm lưu đĩa cục bộ qua interface `StorageService` (để sau này thay bằng IPFS/S3).
  - Ghi lịch sử hoạt động (`AuditEvent`) vào PostgreSQL.
  - Dashboard tổng quan, thống kê Story Point, thông báo in-app.
- **KHÔNG làm ở MVP (không tạo bảng, module, API hay dependency):**
  - Blockchain, Solidity, Web3j, MetaMask, SIWE, Polygon Amoy, IPFS/Pinata, snapshot, xác minh commitment.
  - Quên mật khẩu qua email (SMTP).
  - Xuất báo cáo/tác vụ/lịch ra PDF, CSV, ICS.
  - Module/màn hình Lịch (Calendar).

## 2. Phân quyền công việc (Task Permissions)
- **Trưởng nhóm (`LEADER`):** tạo/sửa/xóa task gốc (và quản lý task trong dự án), phân công thành viên, thiết lập Priority / Deadline / Story Point, xem xét và phê duyệt/từ chối bài nộp.
- **Thành viên (`MEMBER`):** không tạo/xóa task gốc; **được** tạo sub-task (`parent_task_id IS NOT NULL`), tự nhận việc từ Backlog, cập nhật trạng thái việc được giao (`To Do → In Progress → In Review`), bình luận, gắn nhãn, đính kèm tệp và nộp bài.
- Workflow cố định: `BACKLOG → TODO → IN_PROGRESS → IN_REVIEW → DONE`; claim đưa task sang `TODO`; leader duyệt mới đưa task sang `DONE`. Từ chối bài nộp yêu cầu lý do, giữ submission cũ, đưa task về `IN_PROGRESS`; nộp lại tạo submission mới.
- Task có trạng thái chung khi nhiều người được giao; mỗi assignment có acceptance riêng. Chỉ assignment active đã accepted mới được member cập nhật trạng thái/nộp bài. Claim phải nguyên tử; request tranh chấp thất bại nhận `409 Conflict`.
- Story Point chỉ được award sau khi leader duyệt; chia đều cho assignee đã accepted tại thời điểm duyệt, lưu snapshot award gắn submission, không cộng lặp. Giá trị cho phép: `NULL` hoặc `{1, 2, 3, 5, 8, 13, 21}`.
- Project dùng workflow cố định, không triển khai milestone/sprint tùy biến trong MVP. Archive project thay vì xóa cứng. Task có lịch sử/submission không xóa cứng.
- Invitation token phải ngẫu nhiên, dùng một lần, chỉ lưu hash, có expiry và redeem bởi tài khoản có email khớp.
- JWT stateless; logout ở client xóa token. Notification MVP lưu DB/polling; reminder deadline một lần trước hạn 24 giờ, có chống gửi trùng.
- Mọi kiểm tra phân quyền **phải thực thi ở Backend**.

## 3. Ranh giới module (Modular Monolith)
Mỗi package dưới `com.taskorchestrator` là một module độc lập:
- `common`: cấu hình chung, security/JWT, xử lý lỗi chuẩn, pagination, DTO dùng chung.
- `auth`: đăng ký, đăng nhập, đăng xuất.
- `user`: hồ sơ cá nhân, đổi mật khẩu, vô hiệu hóa tài khoản.
- `project`: dự án, lưu trữ, cấu hình quy trình/milestone, thành viên, vai trò, lời mời.
- `task`: task, sub-task, phân công, tự nhận Backlog, nhãn, bình luận, nộp bài, duyệt/từ chối, attachment metadata.
- `storage`: interface `StorageService` + `LocalStorageService` (không chứa logic nghiệp vụ).
- `audit`: ghi và truy vấn/lọc `AuditEvent`.
- `report`: tổng hợp Dashboard và thống kê Story Point.
- `notification`: thông báo in-app.

Quy tắc: không truy cập trực tiếp Repository của module khác; giao tiếp qua Service interface/class công khai hoặc domain event nội bộ.

## 4. Quy ước code & DB
- Package/class theo chuẩn Java; JSON response dùng camelCase; bảng/cột DB dùng `snake_case`.
- Không hard-code secret; đọc qua biến môi trường (`application.yml` + `.env.example`).
- Migration đặt tại `src/main/resources/db/migration/` theo chuẩn Flyway (`V1__init.sql`, `V2__...sql`). Không sửa migration đã merge vào `main`.
- Flyway là nguồn chuẩn của schema; giữ `spring.jpa.hibernate.ddl-auto=none` và không phụ thuộc Hibernate tự tạo bảng.
- Khi cần đọc tài liệu thiết kế: xem [docs/requirements-mvp.md](docs/requirements-mvp.md), [docs/erd-mvp.md](docs/erd-mvp.md), [docs/api-spec.md](docs/api-spec.md).

## 5. Quy ước nhánh & commit
- Nhánh: `<loại>/<mô-tả-ngắn>` — ví dụ `feat/auth-jwt`, `fix/task-claim-race`, `chore/project-skeleton`.
- Commit (Conventional Commits): `feat:`, `fix:`, `docs:`, `refactor:`, `test:`, `chore:`.
- Không push trực tiếp lên `main`; mở Pull Request và có ít nhất 1 thành viên review.
- Không commit `.env`, thư mục `uploads/`, file đề cương PDF hoặc `de-cuong-trang-*.md`.
