# B3 Plan Worklist Implementation Plan

> **For agentic workers:** Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Hiển thị hai bảng công việc phân trang và các mốc cắt theo lịch sử.

**Architecture:** API danh sách bổ sung phạm vi và trang cho từng bảng. Truy vấn SQLite lọc, sắp xếp và lấy đúng trang, sau đó chỉ lấy chi tiết QR và mốc cắt của các dòng thuộc trang đó. Giao diện giữ trạng thái phân trang riêng cho hai bảng.

**Tech Stack:** Laravel 12, SQLite, Blade, JavaScript.

**Spec:** `docs/superpowers/specs/2026-11-12-b3-plan-worklist-design.md`.

## Ràng buộc và ca kiểm tra

- Hai bảng, mỗi bảng 10 dòng mỗi trang. STT tiếp tục qua các trang.
- Tra kế hoạch còn hiệu lực của tài khoản, kể cả kế hoạch hoàn tất. Luồng tìm kế hoạch để quét vẫn xét toàn bộ phạm vi còn việc.
- Kiểm tra QR dài và ký tự HTML, mốc `0` và chiều nghịch, kế hoạch hoàn tất, trang cuối biến mất sau khi lưu, phản hồi đến sau khi đổi kế hoạch.

## API danh sách

- [x] Tạo ca kiểm thử cho `section=pending|completed` và `page`, tra mã hoàn tất với `include_completed=1`, phân quyền, thứ tự và mốc lịch sử.
- [x] Chạy `php vendor/bin/phpunit --filter PlanWorklistPageTest` để xác nhận ca mới phát hiện API thiếu phân trang.
- [x] Thêm `WorklistPageRepository::page(int $userId, ?int $planId, string $section, int $page): array`, trả `rows`, `page`, `last_page`, `total`. Phân trang SQL trước khi đọc nội dung QR và mốc. Dùng chung điều kiện quyền truy cập của `PlanController`.
- [x] Chạy lại kiểm thử PHP và đối chiếu hai bảng với file SQLite hiện tại ở chế độ chỉ đọc.

## Hai bảng và chuyển trang

- [x] Kiểm tra lần đầu chỉ tải bảng trên, mở bảng dưới mới gọi API, chuyển trang độc lập và giữ QR đầy đủ trong ô Lot.
- [x] Cập nhật `b3-api.js`, `b3-state.js`, `cat-day-ui.js`, Blade và CSS. Dùng thông tin tổng số dòng còn việc để bật nút quét. Giữ giá trị QR đầy đủ và dùng CSS để hiển thị dấu lược khi tràn.
- [x] Chạy các kiểm thử JavaScript, PHP và xem bố cục trên trình duyệt với chiều rộng di động và máy tính.
