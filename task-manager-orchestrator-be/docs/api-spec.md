# Danh sách API dự kiến (MVP)

Tiền tố chung: `/api/v1`. Định dạng: JSON (trừ upload/download tệp).  
Xác thực: `Authorization: Bearer <JWT>` (ngoại trừ `/auth/register`, `/auth/login`).

> Auth/User, Project/Membership/Invitation, Task CRUD/assignment/workflow, Submission/Review, comments, labels, attachments, audit, reporting và notification đã được hiện thực. Không có endpoint cho blockchain, IPFS, quên mật khẩu qua email, lịch hay xuất PDF/CSV/ICS.

## 1. Auth (`auth`)
- `POST /api/v1/auth/register` — Đăng ký tài khoản (`username`, `email`, `fullname`, `password`, `phoneNumber`, `address`); password dài 8–72 UTF-8 bytes. Response không chứa hash mật khẩu.
- `POST /api/v1/auth/login` — Đăng nhập bằng `identifier` (email hoặc username) + `password`, trả `accessToken`, `tokenType`, `expiresAt` và hồ sơ an toàn.
- `POST /api/v1/auth/logout` — Đăng xuất phía client (xóa JWT); MVP dùng JWT stateless nên token còn hiệu lực đến khi hết hạn.

## 2. User (`user`)
- `GET /api/v1/users/me` — Xem hồ sơ cá nhân.
- `PATCH /api/v1/users/me` — Cập nhật hồ sơ (không cho sửa trường chỉ đọc).
- `POST /api/v1/users/me/change-password` — Đổi mật khẩu.
- `DELETE /api/v1/users/me` — Vô hiệu hóa tài khoản (soft-delete).

`PATCH /api/v1/users/me` nhận các trường có thể sửa `fullname`, `phoneNumber`, `address`; `username` và `email` là chỉ đọc. Tất cả API ngoài đăng ký/đăng nhập và health/info yêu cầu `Authorization: Bearer <JWT>`. Token có HS256, thời hạn cấu hình được; tài khoản inactive không thể đăng nhập hoặc dùng JWT đã cấp.

## 3. Project (`project`)
- `GET /api/v1/projects` — Danh sách dự án mà người dùng tham gia.
- `POST /api/v1/projects` — Tạo dự án (người tạo thành `LEADER`).
- `GET /api/v1/projects/{projectId}` — Chi tiết dự án.
- `PATCH /api/v1/projects/{projectId}` — Sửa thông tin/cấu hình dự án (`LEADER`).
- `POST /api/v1/projects/{projectId}/archive` — Lưu trữ dự án (`LEADER`).
- `GET /api/v1/projects/{projectId}/members` — Danh sách thành viên.
- `POST /api/v1/projects/{projectId}/members` — Thêm thành viên trực tiếp đã có tài khoản (`LEADER`).
- `PATCH /api/v1/projects/{projectId}/members/{userId}/role` — Đổi vai trò `LEADER`/`MEMBER` (`LEADER`).
- `POST /api/v1/projects/{projectId}/invitations` — Tạo lời mời cho email và role; trả token một lần để gửi cho người được mời (`LEADER`).
- `POST /api/v1/projects/{projectId}/invitations/accept` — Chấp nhận lời mời hợp lệ; yêu cầu đăng nhập bằng đúng email được mời.
- `POST /api/v1/projects/{projectId}/invitations/decline` — Từ chối lời mời hợp lệ.
- `DELETE /api/v1/projects/{projectId}/invitations/{invitationId}` — Thu hồi lời mời đang chờ (`LEADER`).

Project/Membership/Invitation endpoints ở mục này đã được hiện thực. Project chỉ đọc được bởi thành viên active; mọi mutation yêu cầu `LEADER` và project chưa archive. Thành viên được thêm trực tiếp phải có tài khoản active. Invitation token ngẫu nhiên được trả về đúng một lần, chỉ hash SHA-256 được lưu; token hết hạn sau 7 ngày và chỉ tài khoản có email trùng khớp mới được chấp nhận/từ chối.

## 4. Task (`task`) & Storage (`storage`)
- `GET /api/v1/projects/{projectId}/tasks` — Danh sách task (lọc theo `status`, `priority`, `assigneeId`, `labelId`; view Kanban/List được trình bày ở frontend).
- `POST /api/v1/projects/{projectId}/tasks` — Tạo task gốc (`LEADER`) hoặc sub-task (`LEADER`/`MEMBER` khi có `parentTaskId`).
- `GET /api/v1/tasks/{taskId}` — Chi tiết task (gồm sub-tasks, assignments, labels, comments, attachments, submissions).
- `PATCH /api/v1/tasks/{taskId}` — Sửa thông tin task (`LEADER`); thành viên cập nhật trạng thái việc được giao qua endpoint status.
- `DELETE /api/v1/tasks/{taskId}` — Xóa task (`LEADER`).
- `PATCH /api/v1/tasks/{taskId}/status` — Cập nhật trạng thái theo workflow cố định `BACKLOG → TODO → IN_PROGRESS → IN_REVIEW → DONE`; member chỉ cập nhật task có assignment active đã accepted và không thể tự chuyển sang `DONE`.
- `POST /api/v1/tasks/{taskId}/assignments` — Phân công 1 hoặc nhiều thành viên (`LEADER`).
- `POST /api/v1/tasks/{taskId}/claim` — Claim nguyên tử task `BACKLOG`; task chuyển sang `TODO`. Một request thắng, request cạnh tranh nhận `409 Conflict`.
- `POST /api/v1/tasks/{taskId}/accept` — Xác nhận tiếp nhận việc được giao.
- `POST /api/v1/tasks/{taskId}/comments` — Thêm bình luận.
- `GET /api/v1/projects/{projectId}/labels` — Danh sách nhãn dự án.
- `POST /api/v1/projects/{projectId}/labels` — Tạo nhãn.
- `POST /api/v1/tasks/{taskId}/labels/{labelId}` / `DELETE /api/v1/tasks/{taskId}/labels/{labelId}` — Gắn/gỡ nhãn.
- `POST /api/v1/tasks/{taskId}/attachments` — Tải lên tệp tham khảo cho task (multipart, ≤ 25 MB).
- `POST /api/v1/tasks/{taskId}/submissions` — Nộp bài (kèm mô tả); chỉ assignment active đã accepted được nộp khi task ở `IN_REVIEW`, tối đa một submission `PENDING` mỗi task.
- `POST /api/v1/submissions/{submissionId}/attachments` — Đính kèm tệp bàn giao (multipart; chỉ tác giả submission).
- `POST /api/v1/submissions/{submissionId}/review` — Review submission `PENDING` một lần: duyệt (`APPROVED`, task sang `DONE`) hoặc từ chối (`REJECTED`, bắt buộc lý do, task quay về `IN_PROGRESS`) (`LEADER`). Nộp lại tạo submission mới; lịch sử cũ được giữ.
- `GET /api/v1/attachments/{attachmentId}/download` — Tải xuống tệp qua `StorageService` (kiểm tra quyền thành viên dự án).

Các endpoint Task CRUD, member acceptance, assignment, status transition, claim, submission/review, comments, labels và attachments đã được hiện thực. Task/label/comment/attachment chỉ đọc hoặc thay đổi bởi thành viên active của project; mutation yêu cầu project chưa archive. Chỉ `LEADER` tạo task gốc/chỉnh sửa/xóa task/phân công và review submission. Thành viên tạo sub-task, chỉ assignee có assignment active đã accepted mới được đổi trạng thái hoặc nộp bài. Claim dùng row lock trên task và chỉ đổi `BACKLOG` sang `TODO` một lần. Khi duyệt, Story Point được chia cho các assignee active đã accepted và lưu thành contribution award; từ chối bắt buộc lý do, giữ lịch sử, trả task về `IN_PROGRESS` để nộp lại. Tệp lưu ngoài web root với storage key ngẫu nhiên; giới hạn 25 MiB/tệp. Submission attachment chỉ tác giả submission được tải lên. Lịch sử audit được ghi cùng transaction với thao tác nghiệp vụ.

## 5. Audit (`audit`)
- `GET /api/v1/projects/{projectId}/audit-events` — Xem & lọc nhật ký hoạt động (`actorId`, `eventType`, `from`, `to`, `page` mặc định 0, `size` mặc định 20/tối đa 100); chỉ thành viên active của project.

Audit events cho thao tác chính của project, membership/invitation, task/workflow, submission, comment, label và attachment đã được hiện thực; metadata không chứa nội dung tệp hoặc secret.

## 6. Report (`report`)
- `GET /api/v1/projects/{projectId}/dashboard` — Số liệu tổng quan dự án, hoạt động gần đây, việc hôm nay.
- `GET /api/v1/projects/{projectId}/contributions` — Thống kê Story Point & hiệu suất thành viên.

Hai API report yêu cầu thành viên active của project. Dashboard tính task chưa xóa theo trạng thái, tổng số task đang mở, số task quá hạn chưa hoàn tất, task có deadline trong ngày UTC hiện tại và tối đa 10 audit events mới nhất. Contribution report cộng award Story Point đã lưu từ các submission được duyệt trong toàn bộ lịch sử; danh sách gồm các thành viên active, kể cả thành viên chưa có điểm, cùng số task hoàn tất có award cho thành viên đó. Không tính lại điểm từ assignment hiện tại.

## 7. Notification (`notification`)
- `GET /api/v1/notifications?page=0&size=20&unreadOnly=false` — Danh sách thông báo cá nhân, sắp xếp mới nhất trước; `size` tối đa 100.
- `PATCH /api/v1/notifications/{notificationId}/read` — Đánh dấu đã đọc (chỉ chủ sở hữu thông báo; idempotent).
- `POST /api/v1/notifications/read-all` — Đánh dấu tất cả thông báo cá nhân chưa đọc.

Thông báo được tạo cùng transaction khi thành viên được phân công, hoặc khi submission của task được duyệt/từ chối. Deadline reminders được quét định kỳ (mặc định mỗi 60 giây, cấu hình qua `NOTIFICATION_REMINDER_SCAN_INTERVAL_MS`) và gửi một lần cho từng task/người được phân công khi còn 24 giờ; khóa duy nhất trên `(task_id, user_id, deadline_at)` và deduplication key bảo đảm không gửi trùng. Tất cả endpoint chỉ truy cập dữ liệu thuộc tài khoản JWT hiện tại.

## 8. Quy tắc giao dịch và trạng thái
- Mọi mutation kiểm tra membership/role ở backend; project được archive thì không nhận mutation nghiệp vụ mới.
- Một task có trạng thái chung cho mọi assignee. Assignment có trạng thái xác nhận riêng; chỉ assignment active đã accepted được cập nhật tiến độ và nộp bài.
- Từ chối submission không sửa bản ghi cũ và phải tạo lại task ở `IN_PROGRESS`; mỗi task tối đa một submission `PENDING`.
- Contribution Story Point phát sinh đúng một lần khi duyệt; điểm chia đều cho assignment active đã accepted tại thời điểm review và được lưu thành award gắn với submission.
- Invite token ngẫu nhiên chỉ dùng một lần; chỉ lưu hash, có hạn dùng, gắn email/project/role và phải được redeem bởi tài khoản có email khớp.
- Deadline reminder được tạo một lần cho mỗi task/người nhận tại mốc 24 giờ trước hạn; thao tác tạo/gửi phải idempotent.
- Upload giới hạn 25 MiB mỗi file. Download kiểm tra user còn là thành viên active của project chứa task/submission.
