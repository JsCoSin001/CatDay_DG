# Cập nhật Android B3–B4 — Candidate 001 (08/12/2026)

**TEST ONLY — chưa nghiệm thu, không cài vào sản xuất.** Bản vá chỉ có file mới/sửa theo đường dẫn tương đối từ root CatDay_DG-main. Không chứa DB dữ liệu, APK, .env, vendor, C# hay file in tem thực tế. Base ZIP SHA-256: `6d0db6f26a69f4485432954c68eab31aca5266978f711b57e1b7687fe9c6ebab`. Nếu mã nguồn thực tế đã khác, đối chiếu manifest và merge có kiểm soát, không ghi đè mù. Không áp lại Simple Plan/FIX_001.

## 1. Cài thử trên bản sao
1. Dừng các writer đối với DB thử nghiệm. Tạo thư mục riêng, giải nén ZIP base; giữ nguyên ZIP và thư mục chạy thật. Apply ZIP patch vào **root CatDay_DG-main**, nơi có `artisan`, `app`, `android`; không tạo thêm một cấp root. Kiểm tra SHA-256 base và các file trong manifest kèm gói handoff.
2. Chỉ dùng DB offline đã sao lưu nhất quán. Từ root project, chạy (thay các path ví dụ bằng path thật, Python 3.9+):
   ```powershell
   python database/sql/apply_b4_schema_test_copy.py --source "D:\QA\QLSX_v02_offline.db" --output "D:\QA\QLSX_B4_TEST_001.db"
   ```
   Output phải là file mới chưa tồn tại. Tool backup read-only, kiểm tra 0/8 cột -> migration, 8/8 -> kiểm tra rồi không ALTER lại, partial -> dừng. Nguồn không sửa. SQL trực tiếp `database/sql/Migration_B4_20261208.sql` chỉ dùng trên bản sao 0/8 với stop-on-error và rollback khi lỗi; `KIEM_TRA_SCHEMA_B4.sql` chỉ đọc. Không dùng migrate:fresh, không reset DB thật, không chạy DDL snapshot đầy đủ lên DB có dữ liệu.
3. Cấu hình Laravel staging riêng: PHP/extension theo composer.lock, PDO SQLite, mbstring/DOM/ZIP, `composer install` (không update); `.env` test, APP_ENV=testing, APP_KEY test hợp lệ, DB_DATABASE absolute trỏ output mới; rà DB_URL/config cache và session. Chỉ trên staging dùng `php artisan config:clear`, `php artisan route:list --path=api/b4`. Kiểm chứng PRAGMA database_list từ đúng tiến trình phục vụ request trước từng ca ghi; nếu khác thì STOP. Không nối C# đang vận hành vào DB đã migrate. Dữ liệu lịch sử cũ cờ=0 là dữ liệu thử, không dùng để suy ra tồn kho thật.
4. Android Studio: mở thư mục `android`, JDK17, SDK35, Gradle wrapper 8.9, không nâng dependency; cấu hình URL HTTPS staging theo handoff native gốc. Build `cd android; .\gradlew.bat :app:assembleDebug :app:testDebugUnitTest --stacktrace`. Không nới TLS hoặc bypass auth/CSRF. APK debug chỉ dành cho test. So với baseline cùng máy/cấu hình trước khi kết luận lỗi mới.
5. Kiểm thử theo prompt QA mới trong gói handoff. Chỉ Admin/Wh thấy B4; Worker_WH vẫn vào B3. Chọn đúng kế hoạch, quét từng kiện, đọc lại thông tin, nhập ghi chú nếu cần, nhấn xác nhận. Không có nút in. Xác nhận xong giữ kế hoạch, cập nhật tiến độ; không đánh giá hoàn thành. Nếu mất phản hồi, dùng màn hình phục hồi; không tự xóa app data, không retry confirm.

## 2. Rollback (test only)
Dừng writer, lưu evidence/journal pending và xác minh trạng thái trước khi rollback. Khôi phục **đồng bộ cả source và DB test trước migration** từ bản sao lưu; không drop cột trên DB đang sử dụng. Không rollback dữ liệu production theo hướng dẫn này. Không dùng bản C# cũ sửa/hủy lịch sử đã xuất.

## 3. Cổng chuyển giao
T01/T10 còn thiếu runtime, Android chưa build toàn ứng dụng, chưa QA độc lập. T11 chỉ bàn giao candidate mã nguồn; T12 là OpenCode/agent QA do người dùng chạy. B2/B5 còn nguyên TODO. Production NO-GO kể cả B4 test PASS cho đến khi B2 bảo vệ lịch sử và B5 cập nhật báo cáo, hoàn tất hồi quy liên nền tảng.
