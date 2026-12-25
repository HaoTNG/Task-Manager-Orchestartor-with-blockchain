# AGENTS.md — `task-manager-orchestrator-fe`

## 1. Tài liệu thiết kế (nguồn duy nhất)
Thư mục `docs/` chỉ đặt ở repo Backend. Trước khi triển khai feature, đọc:
- `../task-manager-orchestrator-be/docs/requirements-mvp.md`
- `../task-manager-orchestrator-be/docs/erd-mvp.md`
- `../task-manager-orchestrator-be/docs/api-spec.md`

## 2. Phạm vi MVP
- **CÓ trong MVP:**
  - Đăng ký, đăng nhập (email/username + mật khẩu, JWT), đăng xuất.
  - Hồ sơ cá nhân, đổi mật khẩu, vô hiệu hóa tài khoản (soft-delete).
  - Dashboard tổng quan dự án (chỉ số, việc hôm nay, hoạt động gần đây).
  - Quản lý dự án (tạo/sửa/lưu trữ, thành viên, lời mời, vai trò `LEADER`/`MEMBER`).
  - Quản lý công việc (Kanban/List view, Backlog, sub-task, phân công, Priority/Deadline/Story Point có thể trống, bình luận, nhãn, đính kèm tệp tham khảo/bài nộp, nộp bài & duyệt/từ chối).
  - Nhật ký hoạt động (`AuditEvent`) & thống kê đóng góp Story Point.
  - Thông báo in-app.
- **KHÔNG làm ở MVP:**
  - Liên kết ví MetaMask, SIWE, màn hình Blockchain/IPFS, xác minh commitment.
  - Quên mật khẩu qua email.
  - Lịch (Calendar).
  - Xuất báo cáo/tác vụ/lịch ra PDF, CSV, ICS.

## 3. Ranh giới module (chia theo feature)
```text
src/
├── api/             # HTTP client, đính kèm JWT, xử lý lỗi chung
├── components/      # UI component dùng chung (Layout, Sidebar, Modal, Badge...)
├── features/
│   ├── auth/        # Login, Register
│   ├── dashboard/   # Dashboard tổng quan
│   ├── projects/    # Dự án, thành viên, vai trò, lời mời
│   ├── tasks/       # Kanban, List, Task detail drawer, sub-task, nộp bài/duyệt
│   ├── audit/       # Nhật ký hoạt động & thống kê đóng góp
│   ├── notifications/ # Thông báo in-app
│   └── profile/     # Hồ sơ, đổi mật khẩu, vô hiệu hóa tài khoản
├── hooks/           # Custom hooks dùng chung
├── routes/          # Cấu hình router & route guard
└── types/           # TypeScript types dùng chung
```
Quy tắc:
- Không để feature này import trực tiếp component nội bộ của feature khác; chỉ chia sẻ qua `components/`, `hooks/`, `types/`, `api/` hoặc file `index.ts` công khai.
- Kiểm tra vai trò ở UI chỉ để cải thiện UX; phân quyền thật **luôn do Backend thực thi**.

## 4. Quy ước code
- TypeScript `strict: true`; không dùng `any` nếu có thể gõ kiểu rõ ràng.
- File component dùng `PascalCase.tsx`; hooks dùng `useSomething.ts`; util dùng `camelCase.ts`.
- Không hard-code URL API hay secret; đọc từ `import.meta.env.VITE_API_BASE_URL` (khai báo mẫu trong `.env.example`).

## 5. Quy ước nhánh & commit
- Nhánh: `<loại>/<mô-tả-ngắn>` — ví dụ `feat/tasks-kanban`, `fix/auth-redirect`, `chore/project-skeleton`.
- Commit (Conventional Commits): `feat:`, `fix:`, `docs:`, `refactor:`, `test:`, `chore:`.
- Không push trực tiếp lên `main`; mở Pull Request và có ít nhất 1 thành viên review.
- Không commit `.env`, `node_modules/`, `dist/`, file đề cương PDF hoặc `de-cuong-trang-*.md`.
