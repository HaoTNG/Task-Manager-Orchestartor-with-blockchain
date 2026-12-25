# task-manager-orchestrator-contracts

Thư mục chờ (placeholder) cho phần **Smart Contract** của hệ thống **Quản lý công việc nhóm và theo dõi đóng góp dựa trên Blockchain**.

## Trạng thái hiện tại
- **Chưa triển khai.** Trong giai đoạn MVP, toàn bộ nghiệp vụ chạy off-chain trên PostgreSQL (`task-manager-orchestrator-be`).
- Chưa khởi tạo Hardhat, chưa cài đặt dependency, chưa có file `.sol`.

## Định hướng triển khai (sau MVP)
- **Công nghệ dự kiến:** Solidity + Hardhat trên mạng thử nghiệm **Polygon Amoy**.
- **Nguyên tắc kiến trúc (theo mục 5.5 của đề cương):**
  - Hợp đồng thông minh **chỉ lưu `commitmentHash` và mã định danh đối tượng** (không lưu dữ liệu nghiệp vụ đầy đủ, thông tin cá nhân hay tệp đính kèm on-chain).
  - Phần ký, gửi giao dịch (`JSON-RPC`) và theo dõi trạng thái (`PENDING` / `CONFIRMED` / `FAILED`) nằm ở phía Backend (`task-manager-orchestrator-be`), **không** nằm ở Frontend.
  - Phải phân biệt rõ `cid` (IPFS), `manifestHash` / `commitmentHash` và `transactionHash`.

Thư mục chờ (placeholder) cho phần **Smart Contract** của hệ thống **Quản lý công việc nhóm và theo dõi đóng góp dựa trên Blockchain**.

## Trạng thái hiện tại
- **Chưa triển khai.** Trong giai đoạn MVP, toàn bộ nghiệp vụ chạy off-chain trên PostgreSQL (`task-manager-orchestrator-be`).
- Chưa khởi tạo Hardhat, chưa cài đặt dependency, chưa có file `.sol`.

## Định hướng triển khai (sau MVP)
- **Công nghệ dự kiến:** Solidity + Hardhat trên mạng thử nghiệm **Polygon Amoy**.
- **Nguyên tắc kiến trúc (theo mục 5.5 của đề cương):**
  - Hợp đồng thông minh **chỉ lưu `commitmentHash` và mã định danh đối tượng** (không lưu dữ liệu nghiệp vụ đầy đủ, thông tin cá nhân hay tệp đính kèm on-chain).
  - Phần ký, gửi giao dịch (`JSON-RPC`) và theo dõi trạng thái (`PENDING` / `CONFIRMED` / `FAILED`) nằm ở phía Backend (`task-manager-orchestrator-be`), **không** nằm ở Frontend.
  - Phải phân biệt rõ `cid` (IPFS), `manifestHash` / `commitmentHash` và `transactionHash`.
