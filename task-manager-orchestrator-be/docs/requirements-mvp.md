# Yêu cầu MVP — Hệ thống quản lý công việc nhóm

> Tài liệu này tổng hợp phạm vi MVP đã thống nhất cho nhóm 4 sinh viên (ưu tiên cao hơn đề cương PDF nếu có khác biệt).

## 1. Tác nhân (Actors)
- **Khách truy cập:** Đăng ký, đăng nhập.
- **Người dùng (đã đăng nhập):** Quản lý hồ sơ cá nhân, đổi mật khẩu, vô hiệu hóa tài khoản, tạo/tham gia dự án, xem Dashboard & thông báo.
- **Trưởng nhóm (`LEADER` – theo từng dự án):** Quản lý thông tin/lưu trữ/cấu hình dự án, phân vai trò thành viên, tạo/sửa/xóa task gốc, phân công, đặt Priority/Deadline/Story Point, duyệt/từ chối bài nộp.
- **Thành viên (`MEMBER` – theo từng dự án):** Xem dự án, tạo sub-task, tự nhận việc từ Backlog, xác nhận tiếp nhận & cập nhật trạng thái việc được giao, bình luận, gắn nhãn, đính kèm tệp, nộp bài.

## 2. Chức năng thuộc MVP
| Phân hệ | Chức năng MVP |
| :--- | :--- |
| Tài khoản & Quyền truy cập | Đăng ký (`username`, `fullname`, `email` unique, `password` Bcrypt, `phone_number`, `address`), đăng nhập (email/username + password → JWT), đăng xuất, xem/cập nhật hồ sơ, đổi mật khẩu, vô hiệu hóa tài khoản (soft-delete). |
| Quản lý Dự án | Tạo dự án (người tạo là `LEADER`), sửa, lưu trữ, thêm thành viên trực tiếp hoặc qua lời mời an toàn, chấp nhận/từ chối lời mời, phân vai trò `LEADER`/`MEMBER`. Workflow MVP dùng trạng thái task cố định; chưa hỗ trợ cấu hình cột hay milestone. |
| Quản lý Công việc | Kanban & List view, CRUD task gốc (`LEADER`), tạo sub-task (`LEADER` & `MEMBER`), phân công 1 hoặc nhiều người, Priority/Deadline/Story Point (`deadline` và `story_point` có thể `NULL`; nếu có thì dùng `{1, 2, 3, 5, 8, 13, 21}`), tự nhận việc từ Backlog nguyên tử, bình luận, nhãn (Labels), đính kèm tệp tham khảo hoặc bài nộp (lưu đĩa cục bộ qua `StorageService`), nộp bài (`IN_REVIEW`), duyệt (`DONE`) / từ chối để task quay lại `IN_PROGRESS`. |
| Theo dõi Đóng góp & Hoạt động | Ghi `AuditEvent` vào PostgreSQL cho các thao tác nghiệp vụ quan trọng; xem & lọc nhật ký theo thành viên, khoảng thời gian, loại hành động; thống kê Story Point & hiệu suất cá nhân/nhóm. |
| Dashboard & Thông báo | Dashboard tổng quan dự án (chỉ số, việc hôm nay, hoạt động gần đây); thông báo in-app (phân công, nhắc hạn, duyệt/từ chối). |

## 3. Ma trận phân quyền công việc
| Thao tác | `LEADER` | `MEMBER` |
| :--- | :---: | :---: |
| Tạo / sửa / xóa task gốc | Có | Không |
| Tạo sub-task (`parent_task_id IS NOT NULL`) | Có | Có |
| Phân công / đặt Priority, Deadline, Story Point | Có | Không |
| Tự nhận việc từ Backlog | Có | Có |
| Xác nhận tiếp nhận & đổi trạng thái việc được giao | Có | Có |
| Bình luận, gắn nhãn, đính kèm tệp tham khảo | Có | Có |
| Nộp bài (`submission`) | Có | Có (việc được giao) |
| Phê duyệt / từ chối bài nộp | Có | Không |

## 6. Quyết định nghiệp vụ đã chốt

- Trạng thái task cố định: `BACKLOG → TODO → IN_PROGRESS → IN_REVIEW → DONE`. Claim từ Backlog chuyển task sang `TODO`; member có assignment active được chuyển `TODO → IN_PROGRESS → IN_REVIEW`; leader review thành công chuyển `IN_REVIEW → DONE`. Mọi chuyển đổi khác bị từ chối.
- Từ chối submission yêu cầu lý do, giữ nguyên submission cũ ở `REJECTED` và đưa task về `IN_PROGRESS`. Thành viên nộp lại bằng submission mới; mỗi task chỉ có tối đa một submission `PENDING` tại một thời điểm.
- Task có trạng thái chung dù có nhiều assignee. Assignment lưu xác nhận riêng (`PENDING`/`ACCEPTED`); chỉ assignee đã chấp nhận mới được cập nhật trạng thái hoặc nộp bài.
- Claim phải được xử lý nguyên tử; chỉ một thành viên nhận được task Backlog. Request cạnh tranh sau đó nhận `409 Conflict`.
- Story Point được cộng sau khi leader duyệt submission. Với nhiều assignee, điểm được chia đều cho các assignment đã `ACCEPTED` tại thời điểm duyệt; lưu award gắn với submission để không bị tính lại hoặc thay đổi khi assignment về sau thay đổi. Giá trị award có thể là số thập phân.
- Project MVP dùng workflow cố định, chưa có milestone/sprint hay cấu hình trạng thái tùy chỉnh. Project được archive thay vì xóa cứng.
- Lời mời có token ngẫu nhiên dùng một lần, chỉ lưu hash token, có hạn dùng và gắn với email/project/role. Người nhận phải đăng nhập bằng đúng email. Có thể mời lại sau khi lời mời cũ hết hạn/bị từ chối/thu hồi.
- JWT stateless; logout phía client xóa token. Token đã cấp có hiệu lực đến khi hết hạn; chưa có blacklist/refresh-token store.
- Notification lưu trong PostgreSQL và client polling. Reminder MVP gửi một lần trước deadline 24 giờ, có khóa chống gửi trùng. Chưa dùng WebSocket.
- Attachment tối đa 25 MB mỗi file, lưu ngoài thư mục public bằng storage key ngẫu nhiên; chỉ thành viên project được truy cập. Metadata không chứa nội dung file.
- Audit event của thao tác nghiệp vụ được ghi cùng transaction với thay đổi chính; không đưa secret hoặc dữ liệu nhạy cảm vào metadata.

## 7. Quy tắc triển khai dữ liệu

- Email/username được trim và chuẩn hóa chữ thường trước khi lưu/tra cứu; unique không phân biệt hoa thường.
- Không xóa cứng user/project/task có lịch sử nghiệp vụ. Tài khoản soft-delete; project archive; task có hoạt động/submission không xóa cứng.
- Các bảng dùng UUID; thời điểm lưu dưới dạng `timestamptz` UTC. Mọi quyền vẫn phải được kiểm tra ở backend, kể cả khi có FK/CHECK/index hỗ trợ tính toàn vẹn.

## 4. Ngoài phạm vi MVP (để sau)
- Smart contract Solidity, Hardhat, Web3j, Polygon Amoy, liên kết ví MetaMask, SIWE, Block Explorer.
- Lưu trữ phân tán IPFS/Pinata, CID.
- Snapshot & xác minh commitment (`MATCH` / `MISMATCH` / `UNAVAILABLE`).
- Quên mật khẩu qua email (SMTP).
- Xuất báo cáo/tác vụ/lịch dạng PDF, CSV, ICS.
- Màn hình & API Lịch (Calendar).

## 5. Yêu cầu phi chức năng MVP
- **Hiệu năng:** Truy vấn off-chain < 1.5s (95% request); tải tệp < 25 MB trong ≤ 5s; Dashboard/thống kê < 2.5s.
- **Bảo mật:** Bcrypt hash mật khẩu, JWT có thời hạn, RBAC theo dự án tại Backend, không trả về `password_hash`, không lưu secret trong mã nguồn.
- **Độ tin cậy:** Sao lưu PostgreSQL định kỳ, xử lý đồng thời khi tự nhận task từ Backlog.
