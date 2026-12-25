# task-manager-orchestrator-fe

Frontend MVP (React + TypeScript + Tailwind CSS + Vite, tổ chức theo feature) cho **Hệ thống quản lý công việc nhóm và theo dõi đóng góp**.

> **Lưu ý phạm vi MVP:** Chưa có màn hình liên kết ví Web3/MetaMask, SIWE, bản ghi Blockchain/IPFS, quên mật khẩu qua email, lịch (Calendar) hay xuất PDF/CSV/ICS.

## Công nghệ (các phiên bản cụ thể là đề xuất cho MVP)
- **React 19** + **TypeScript 5.7**
- **Tailwind CSS 4** (`@tailwindcss/vite`)
- **Vite 6**

## Tài liệu thiết kế
Tài liệu yêu cầu, ERD và đặc tả API MVP được đặt tập trung ở repo Backend:
- `../task-manager-orchestrator-be/docs/requirements-mvp.md`
- `../task-manager-orchestrator-be/docs/erd-mvp.md`
- `../task-manager-orchestrator-be/docs/api-spec.md`
- Quy ước phát triển cho thành viên & AI agent: [AGENTS.md](AGENTS.md)

## Cách chạy cục bộ
1. Sao chép `.env.example` thành `.env`:
   ```powershell
   Copy-Item .env.example .env
   ```
2. Cài đặt dependency:
   ```powershell
   npm install
   ```
3. Chạy dev server (`http://localhost:5173`):
   ```powershell
   npm run dev
   ```
4. Build production:
   ```powershell
   npm run build
   ```
