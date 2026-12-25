# Danh sách API dự kiến (MVP)

Tiền tố chung: `/api/v1`. Định dạng: JSON (trừ upload/download tệp).  
Xác thực: `Authorization: Bearer <JWT>` (ngoại trừ `/auth/register`, `/auth/login`).

> **Chưa triển khai ở giai đoạn dựng khung.** Không có endpoint cho blockchain, IPFS, quên mật khẩu qua email, lịch hay xuất PDF/CSV/ICS.

## 1. Auth (`auth`)
- `POST /api/v1/auth/register` — Đăng ký tài khoản (`username`, `email`, `fullname`, `password`, `phoneNumber`, `address`).
- `POST /api/v1/auth/login` — Đăng nhập bằng `email` hoặc `username` + `password`, trả về JWT.
- `POST /api/v1/auth/logout` — Đăng xuất (phía client hủy token / thu hồi nếu cần).

## 2. User (`user`)
- `GET /api/v1/users/me` — Xem hồ sơ cá nhân.
- `PATCH /api/v1/users/me` — Cập nhật hồ sơ (không cho sửa trường chỉ đọc).
- `POST /api/v1/users/me/change-password` — Đổi mật khẩu.
- `DELETE /api/v1/users/me` — Vô hiệu hóa tài khoản (soft-delete).

## 3. Project (`project`)
- `GET /api/v1/projects` — Danh sách dự án mà người dùng tham gia.
- `POST /api/v1/projects` — Tạo dự án (người tạo thành `LEADER`).
- `GET /api/v1/projects/{projectId}` — Chi tiết dự án.
- `PATCH /api/v1/projects/{projectId}` — Sửa thông tin/cấu hình dự án (`LEADER`).
- `POST /api/v1/projects/{projectId}/archive` — Lưu trữ dự án (`LEADER`).
- `GET /api/v1/projects/{projectId}/members` — Danh sách thành viên.
- `POST /api/v1/projects/{projectId}/members` — Thêm thành viên trực tiếp hoặc mời (`LEADER`).
- `PATCH /api/v1/projects/{projectId}/members/{userId}/role` — Đổi vai trò `LEADER`/`MEMBER` (`LEADER`).
- `POST /api/v1/projects/{projectId}/invitations/accept` — Chấp nhận lời mời.
- `POST /api/v1/projects/{projectId}/invitations/decline` — Từ chối lời mời.

## 4. Task (`task`) & Storage (`storage`)
- `GET /api/v1/projects/{projectId}/tasks` — Danh sách task (lọc theo status, priority, assignee, label, backlog, view Kanban/List).
- `POST /api/v1/projects/{projectId}/tasks` — Tạo task gốc (`LEADER`) hoặc sub-task (`LEADER`/`MEMBER` khi có `parentTaskId`).
- `GET /api/v1/tasks/{taskId}` — Chi tiết task (gồm sub-tasks, assignments, labels, comments, attachments, submissions).
- `PATCH /api/v1/tasks/{taskId}` — Sửa thông tin task (`LEADER`); thành viên cập nhật trạng thái việc được giao qua endpoint status.
- `DELETE /api/v1/tasks/{taskId}` — Xóa task (`LEADER`).
- `PATCH /api/v1/tasks/{taskId}/status` — Cập nhật trạng thái (`To Do → In Progress → In Review`).
- `POST /api/v1/tasks/{taskId}/assignments` — Phân công 1 hoặc nhiều thành viên (`LEADER`).
- `POST /api/v1/tasks/{taskId}/claim` — Tự nhận việc từ Backlog (xử lý đồng thời).
- `POST /api/v1/tasks/{taskId}/accept` — Xác nhận tiếp nhận việc được giao.
- `POST /api/v1/tasks/{taskId}/comments` — Thêm bình luận.
- `GET /api/v1/projects/{projectId}/labels` — Danh sách nhãn dự án.
- `POST /api/v1/projects/{projectId}/labels` — Tạo nhãn.
- `POST /api/v1/tasks/{taskId}/labels/{labelId}` / `DELETE /api/v1/tasks/{taskId}/labels/{labelId}` — Gắn/gỡ nhãn.
- `POST /api/v1/tasks/{taskId}/attachments` — Tải lên tệp tham khảo cho task (multipart, ≤ 25 MB).
- `POST /api/v1/tasks/{taskId}/submissions` — Nộp bài (kèm mô tả & tệp bàn giao tùy chọn).
- `POST /api/v1/submissions/{submissionId}/attachments` — Đính kèm thêm tệp vào bài nộp.
- `POST /api/v1/submissions/{submissionId}/review` — Phê duyệt (`APPROVED`) hoặc từ chối (`REJECTED` kèm lý do) (`LEADER`).
- `GET /api/v1/attachments/{attachmentId}/download` — Tải xuống tệp qua `StorageService` (kiểm tra quyền thành viên dự án).

## 5. Audit (`audit`)
- `GET /api/v1/projects/{projectId}/audit-events` — Xem & lọc nhật ký hoạt động (`actorId`, `eventType`, `from`, `to`, phân trang).

## 6. Report (`report`)
- `GET /api/v1/projects/{projectId}/dashboard` — Số liệu tổng quan dự án, hoạt động gần đây, việc hôm nay.
- `GET /api/v1/projects/{projectId}/contributions` — Thống kê Story Point & hiệu suất thành viên.

## 7. Notification (`notification`)
- `GET /api/v1/notifications` — Danh sách thông báo cá nhân.
- `PATCH /api/v1/notifications/{notificationId}/read` — Đánh dấu đã đọc.
- `POST /api/v1/notifications/read-all` — Đánh dấu tất cả đã đọc.
