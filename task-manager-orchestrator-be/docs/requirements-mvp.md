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
| Quản lý Dự án | Tạo dự án (người tạo là `LEADER`), sửa, lưu trữ, cấu hình quy trình/milestone cơ bản, thêm thành viên trực tiếp hoặc qua liên kết mời, chấp nhận/từ chối lời mời, phân vai trò `LEADER`/`MEMBER`. |
| Quản lý Công việc | Kanban & List view, CRUD task gốc (`LEADER`), tạo sub-task (`LEADER` & `MEMBER`), phân công 1 hoặc nhiều người, Priority/Deadline/Story Point (`deadline` và `story_point` có thể `NULL`, Story Point gợi ý theo dãy Fibonacci), tự nhận việc từ Backlog (xử lý race condition), bình luận, nhãn (Labels), đính kèm tệp tham khảo hoặc bài nộp (lưu đĩa cục bộ qua `StorageService`), nộp bài (`IN_REVIEW`), duyệt (`DONE`) / từ chối kèm lý do. |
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
