# ERD đề xuất cho MVP (PostgreSQL)

> **Lưu ý:** Đây là ERD khái niệm. Schema triển khai và các ràng buộc chi tiết được định nghĩa trong Flyway migration `src/main/resources/db/migration/V1__init.sql`. Không tạo các bảng blockchain (`blockchain_audit_record`, `snapshot`, `blockchain_transaction`, `verification_result`).

```mermaid
erDiagram
    USERS ||--o{ MEMBERSHIPS : "tham gia"
    PROJECTS ||--o{ MEMBERSHIPS : "co thanh vien"
    USERS ||--o{ PROJECTS : "tao (created_by)"
    PROJECTS ||--o{ TASKS : "chua"
    TASKS ||--o{ TASKS : "sub-task (parent_task_id)"
    TASKS ||--o{ TASK_ASSIGNMENTS : "phan cong"
    USERS ||--o{ TASK_ASSIGNMENTS : "duoc giao / nguoi giao"
    TASKS ||--o{ TASK_SUBMISSIONS : "co bai nop"
    USERS ||--o{ TASK_SUBMISSIONS : "nop / duyet"
    TASKS ||--o{ ATTACHMENTS : "tep tham khao (nullable)"
    TASK_SUBMISSIONS ||--o{ ATTACHMENTS : "tep bai nop (nullable)"
    TASKS ||--o{ TASK_COMMENTS : "binh luan"
    USERS ||--o{ TASK_COMMENTS : "viet"
    PROJECTS ||--o{ LABELS : "dinh nghia"
    TASKS ||--o{ TASK_LABELS : "gan nhan"
    LABELS ||--o{ TASK_LABELS : "thuoc"
    PROJECTS ||--o{ AUDIT_EVENTS : "ghi nhan"
    USERS ||--o{ AUDIT_EVENTS : "thuc hien (actor_id)"
    TASKS ||--o{ AUDIT_EVENTS : "lien quan (nullable)"
    USERS ||--o{ NOTIFICATIONS : "nhan"

    USERS {
        uuid id PK
        varchar username UK "NOT NULL"
        varchar email UK "NOT NULL, UNIQUE"
        varchar fullname "NOT NULL"
        varchar password_hash "NOT NULL (Bcrypt)"
        varchar phone_number "NULL"
        text address "NULL"
        boolean is_active "NOT NULL DEFAULT true"
        timestamptz deactivated_at "NULL (soft-delete)"
        timestamptz created_at "NOT NULL"
        timestamptz updated_at "NOT NULL"
    }

    PROJECTS {
        uuid id PK
        varchar project_name "NOT NULL"
        text description "NULL"
        varchar status "ACTIVE | ARCHIVED"
        uuid created_by FK "-> USERS.id"
        timestamptz created_at
        timestamptz updated_at
        timestamptz archived_at "NULL"
    }

    MEMBERSHIPS {
        uuid user_id PK, FK
        uuid project_id PK, FK
        varchar project_role "LEADER | MEMBER"
        varchar membership_status "INVITED | ACTIVE | DECLINED | REMOVED"
        timestamptz joined_at "NULL"
    }

    TASKS {
        uuid id PK
        uuid project_id FK
        uuid parent_task_id FK "NULL (self-ref)"
        varchar title "NOT NULL"
        text description "NULL"
        varchar priority "LOW | MEDIUM | HIGH | URGENT"
        varchar status "BACKLOG | TODO | IN_PROGRESS | IN_REVIEW | DONE"
        timestamptz deadline "NULL (cho phep de trong)"
        int story_point "NULL (Fibonacci, cho phep de trong)"
        uuid created_by FK "-> USERS.id"
        timestamptz created_at
        timestamptz updated_at
        timestamptz completed_at "NULL"
    }

    TASK_ASSIGNMENTS {
        uuid id PK
        uuid task_id FK
        uuid assigned_by FK "NULL neu tu nhan"
        uuid assigned_to FK
        varchar acceptance_status "PENDING | ACCEPTED"
        timestamptz assigned_at
        timestamptz accepted_at "NULL"
    }

    TASK_SUBMISSIONS {
        uuid id PK
        uuid task_id FK
        uuid submitted_by FK
        text result_description "NULL"
        varchar approval_status "PENDING | APPROVED | REJECTED"
        uuid reviewed_by FK "NULL"
        text review_comment "NULL"
        timestamptz submitted_at
        timestamptz reviewed_at "NULL"
    }

    ATTACHMENTS {
        uuid id PK
        uuid task_id FK "NULL"
        uuid submission_id FK "NULL"
        varchar file_name "NOT NULL"
        varchar content_type "NOT NULL"
        bigint file_size "NOT NULL"
        varchar storage_key "NOT NULL (qua StorageService)"
        uuid uploaded_by FK "-> USERS.id"
        timestamptz uploaded_at
    }

    TASK_COMMENTS {
        uuid id PK
        uuid task_id FK
        uuid user_id FK
        text content "NOT NULL"
        timestamptz created_at
    }

    LABELS {
        uuid id PK
        uuid project_id FK
        varchar name "NOT NULL"
        varchar color "NULL"
    }

    TASK_LABELS {
        uuid task_id PK, FK
        uuid label_id PK, FK
    }

    AUDIT_EVENTS {
        uuid id PK
        uuid project_id FK
        uuid task_id FK "NULL"
        uuid actor_id FK "-> USERS.id"
        varchar event_type "NOT NULL"
        text description "NULL"
        jsonb metadata "NULL"
        timestamptz occurred_at "NOT NULL"
    }

    NOTIFICATIONS {
        uuid id PK
        uuid user_id FK
        uuid project_id FK "NULL"
        uuid task_id FK "NULL"
        varchar type "NOT NULL"
        varchar title "NOT NULL"
        text content "NULL"
        boolean is_read "NOT NULL DEFAULT false"
        timestamptz created_at "NOT NULL"
    }
```

## Ràng buộc quan trọng được áp dụng trong Flyway V1
1. `users.email` và `users.username`: `UNIQUE`.
2. `attachments`: `CHECK ((task_id IS NOT NULL) <> (submission_id IS NOT NULL))` — bắt buộc gắn **đúng một** trong hai (`task` hoặc `submission`).
3. `tasks`: `deadline` và `story_point` cho phép `NULL`.
4. `users`: xóa tài khoản dùng `is_active = false`, `deactivated_at = now()`, không xóa cứng để giữ khóa ngoại từ `audit_events`, `task_submissions`, `task_comments`.
5. `tasks` tự nhận từ Backlog: dùng khóa lạc quan (`@Version`) hoặc câu lệnh `UPDATE` có điều kiện để tránh 2 thành viên nhận trùng.

## Bổ sung trong schema MVP đã chốt

Migration V1 triển khai thêm các dữ liệu phục vụ quy tắc nghiệp vụ mà ERD khái niệm chưa thể hiện đầy đủ:

- `project_invitations`: email/role được mời, hash token, trạng thái, hạn dùng, người mời/người nhận và thời điểm phản hồi/thu hồi. Token thô không lưu trong DB.
- `task_assignments`: `assignment_status` (active/removed), xác nhận riêng từng assignee và các mốc giao/nhận; trạng thái task vẫn dùng chung.
- `tasks.version` và `tasks.deleted_at`: hỗ trợ optimistic locking và soft-delete task.
- `task_submissions`: nhiều lần nộp theo thời gian, nhưng unique partial index chỉ cho phép một submission `PENDING` trên mỗi task.
- `submission_contribution_awards`: snapshot điểm đã chia cho từng user theo submission được duyệt; unique theo submission/user để tránh cộng lặp.
- `task_deadline_reminders`: một lần nhắc 24 giờ trước hạn cho mỗi task/user, hỗ trợ xử lý idempotent.
- Unique index trên `lower(username)`, `lower(email)` và `lower(labels.name)` để tránh trùng không phân biệt hoa thường.

Các quy tắc chuyển trạng thái, quyền truy cập, bảo đảm lời mời đúng email và invariant “project luôn có leader” phải được thực thi ở tầng service/transaction; constraint SQL không thay thế authorization trong backend.
