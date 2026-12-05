# Lập kế hoạch cắt dây đơn giản — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox syntax.

**Goal:** Nhập một Excel ERP, chọn tồn và tạo kế hoạch B2 cho một Worker_WH, tiếp tục nhiều người trong một phiên.
**Architecture:** PHP/Laravel, SQLite chung, dữ liệu Excel tạm trong bộ nhớ trình duyệt và token được xác thực/mã hóa; không lưu Excel vào DB. Tách nghiệp vụ tạo mới khỏi thực hiện QR.
**Tech Stack:** PHP 8.2+, Laravel 12, PDO SQLite, ZipArchive, DOM, JavaScript thuần.
**Spec:** HANDOFF_CatDay_DG_B3.md và phê duyệt 34 câu trong chat.

## Constraints
- Admin/Wh hoạt động; Worker_WH hoạt động là người cắt; mỗi lần lưu một người.
- Một file một đơn hàng và một đối tượng công nợ, cột cố định dòng 6; giữ từng dòng; không giới hạn nhu cầu Excel.
- Hậu tố số >= max hiện có + 1; không ghi đè; cảnh báo có kế hoạch với nút xem/tiếp tục/hủy.
- Hai tab Cuộn chẵn/Cuộn lẻ; dữ liệu nháp giữ khi chuyển tab; gộp nguồn trước lưu; snapshot kiểm tra lại trong BEGIN IMMEDIATE.
- Chỉ ghi 5 bảng kế hoạch, không ghi lịch sử thực hiện; giữ B1/B2/QR; đóng gói diff.

## Tasks
- [x] T1. Test trước: parser dòng Excel, cú pháp cắt, hậu tố và mã trùng. Implement `ExcelOrderService` và `SimplePlanRules`.
- [x] T2. Test trước với SQLite bản sao: `SimplePlanRepository(PDO)`, `SimplePlanService::save(...)`; test quyền, snapshot, gộp dòng, cuộn chẵn/lẻ, thiếu/thừa Excel, rollback, mã trùng. Dùng `B3Transaction` ở biên HTTP.
- [x] T3. Test luồng HTTP/quyền và UI: route/page, `SimplePlanController`, token import, tra cứu và ghi, account menu; UI hai tab và tiến độ theo dòng. Không sửa API thực hiện.
- [x] T4. PHP lint, kiểm thử core và JS, kiểm tra diff, README triển khai và ZIP. Nếu thiếu runtime báo rõ; không giả lập kết quả Laravel hoặc Windows Forms.

## Review focus
- Mã gốc chứa `_`/`%`, so sánh literal; hậu tố số; stale stock và trùng suffix dưới lock.
- Dòng Excel trùng mã và cùng nguồn: gộp nhu cầu, không gộp đoạn cắt.
- Cuộn lẻ không đúng nguồn QR: loại khỏi tồn; B2/B3 tính chuyển lẻ có thể khác khi lịch sử lỗi.
- Request giả mạo người cắt/mã SP, role bị thu hồi, token phiên khác.
- Đơn hàng sai cấu trúc, dữ liệu số không nguyên, ZIP/XML bất thường, lỗi sau khi bắt đầu ghi.

## Execution ledger

- Workspace: isolated extraction of the supplied ZIP; no original source changed. No independent subagent/reviewer available.
- T1: RED missing Rules, GREEN core tests; native PHP XLSX reader remains unverified because zip/dom missing.
- T2: RED repository missing, GREEN PHP core + real SQLite copy tests using test-only Python bridge; forced insert failure rollback.
- T3: JS rule tests RED/GREEN, browser tests use real Chromium with mocked fetch. Added Laravel HTTP feature tests, not executable here.
- T4: full JS regression 105 pass / 43 skip / 0 fail, PHP syntax checks pass. Laravel test command blocked by missing vendor/autoload.php. Native Windows Forms, full HTTP+QR and actual concurrent requests remain acceptance gates.
- Ruling: encrypted token in browser memory (not DB sessions); exclude inconsistent conversion histories for safety; manual refresh/re-confirm stock after stale error. See HUONG_DAN_CAP_NHAT.md.
