# CatDay_DG — Android Native 0.1.0-alpha

**TRẠNG THÁI: MÃ NGUỒN ALPHA. Chưa build APK, chưa nghiệm thu; chỉ dùng với máy chủ và database thử nghiệm. Không đưa vào sản xuất.**

## 1. Phạm vi và nguồn thiết kế
- Nguồn Laravel: CatDay_DG-main.zip do người dùng cung cấp.
- UI chuẩn đối chiếu: `android/docs/UI-v04-approved.html` (bản bổ sung Excel, gộp UI-12, combobox vật tư, combobox cuộn lẻ, đổi mật khẩu). Đây là tài liệu tham chiếu, không chạy trong ứng dụng.
- Mã Android: Kotlin, Jetpack Compose, native Activity, ViewModel, OkHttp, CameraX/ML Kit; không WebView, không HTML/JS runtime.
- Android truy cập Laravel qua HTTPS; không truy cập trực tiếp SQLite sản xuất. Services/Repositories, thuật toán cắt, logic điều chỉnh B2 và schema gốc không thay đổi.
- Không xây dựng định vị Wi-Fi, máy in SDK, mẫu tem mới hay chức năng chưa được duyệt. UI-10 vẫn là bản xem trước trong tài liệu UI; chưa được triển khai thành màn in thật trong APK.
- Bố cục Compose được chuyển theo mẫu đã duyệt, chưa render trên POS để xác nhận kích thước hoặc so sánh hình ảnh. Không coi là khớp pixel; cần người dùng duyệt trên thiết bị trước khi phát hành.

## 2. Các file chính
| File | Chức năng |
|---|---|
| `android/app/src/main/java/vn/catday/dg/MainActivity.kt` | Giao diện Compose, điều hướng, bộ chọn vật tư/cuộn lẻ, đổi mật khẩu, keyboard-wedge |
| `AppModel.kt` (cùng thư mục) | ViewModel, luồng B3 và Simple Plan, lưu/khôi phục giao dịch |
| `Api.kt` | Native HTTP JSON/multipart, session cookie, CSRF, HTTPS, không tự retry ghi |
| `Rules.kt` | Preview cắt và kiểm tra chuỗi chiều dài cục bộ |
| `Journal.kt` | Nhật ký giao dịch AtomicFile, thư mục riêng noBackup |
| `NativeCamera.kt` | CameraX + ML Kit QR, dự phòng cho đầu đọc |
| `app/Http/Controllers/B3/MobileOperationController.php` | API đọc trạng thái token trong B3ThaoTac, kiểm tra người gửi/plan/item/QR |
| `routes/web.php` | Chỉ thêm 1 GET route `/api/b3/operations/{token}` |
| `tests/Feature/B3/MobileOperationRecoveryTest.php` | Test API phục hồi (chưa chạy trong môi trường hiện tại) |

## 3. Bản chuyển đổi hiện tại
| UI | Mã đã viết | Điểm cần nghiệm thu |
|---|---|---|
| 01/02/03 | Login thật, WH/Admin về Home, quyền khác vào B3; xem công việc và chọn kế hoạch | Phân quyền với tài khoản thật, kích thước màn hình, tìm kiếm/phân trang |
| 04/05 | QR keyboard wedge với ENTER suffix hoặc camera ML Kit; resolve, chọn ngữ cảnh | Cấu hình đầu đọc POS, kiểm tra QR thực tế, quyền camera |
| 06 | Lấy 1 cuộn bằng API đang dùng | FIFO, đồng thời, nhật ký, số lượng |
| 07A | Nhập số cuối, chọn chiều, preview số đầu | Quy cách và trường hợp biên |
| 07B | Chỉ đọc số đầu/cuối từ DB, không gửi end_value/direction khi cắt cuộn lẻ | So sánh dữ liệu trước/sau, B2 cập nhật đồng thời |
| 08/09 | Chọn nhóm/đoạn, hiển thị số cuối sau cắt, gửi source_version/expected_cut_length/operation_token, cập nhật phiên từ Laravel | Luồng cắt liên tục thật, xử lý hết đoạn, B2 hủy, sai lệch dữ liệu |
| 11 | Nhật ký ghi trước khi gửi; kiểm tra token trên server khi không rõ kết quả | Mất mạng/force-stop; chưa có phương án xử lý tự động khi NOT_FOUND hoặc không rõ kết quả lưu kế hoạch; giữ khóa, yêu cầu quản trị đối chiếu |
| 12A/12B | Android file picker gửi XLSX thật; tự chuyển sau import/status; thẻ thông tin, combobox vật tư/cuộn lẻ; nhiều quy cách/nhóm cắt; kiểm tra và lưu qua API | File ERP thật; người cắt; tồn/snapshot; cảnh báo đơn hàng đã có kế hoạch; xác nhận hồi quy |
| Đổi mật khẩu | Hộp thoại cho mọi tài khoản đã đăng nhập, API hiện có | Giới hạn bcrypt, phiên sau khi đổi |
| 10 | Chỉ có mẫu tham chiếu HTML; không triển khai in | Chờ xác định SDK, mẫu tem, phạm vi được duyệt |

### Quyết định kỹ thuật tạm thời, chưa chốt bản production
- Phiên alpha tái sử dụng Session/Cookie/CSRF của Laravel thay vì đưa Sanctum vào ngay. Điều này giữ hợp đồng import Excel đang ràng buộc session và không làm thay đổi hệ thống người dùng, schema. Đây là khác biệt so với kế hoạch Mobile API + Bearer Token trước đó. Cần chốt trước production; không coi Session là quyết định cuối cùng.
- Nhật ký pending dùng AtomicFile, không Room. Cookie chỉ giữ trong RAM, không lưu mật khẩu. Khi app bị kill, phải đăng nhập lại đúng tài khoản trước khi phục hồi.
- `minSdk=26`, `compileSdk/targetSdk=35`, Android Gradle Plugin 8.7.3, Kotlin 2.0.21, JDK 17, Gradle 8.9 là cấu hình khởi đầu; cần kiểm tra model POS và khả năng tương thích SDK. Không phải thông số đã kiểm chứng trên POS.
- Không cache tồn kho offline để thực hiện giao dịch. Không retry tự động, không tạo giao dịch mới khi trạng thái chưa rõ. Một giao dịch pending khóa các thao tác ghi trên thiết bị, kể cả đăng nhập bằng tài khoản khác. Không xóa dữ liệu ứng dụng để bỏ qua khóa. Trường hợp NOT_FOUND hoặc lưu kế hoạch chưa rõ phải đối chiếu trên server và thực tế trước khi quyết định hướng xử lý; cần thống nhất quy trình giải tỏa trước production. UI và backend chưa có cơ chế giải tỏa thủ công có audit.
- Thông tin nhu cầu Excel và tồn kho đọc từ API. Alpha chưa chuyển đầy đủ phần tổng hợp lịch sử kế hoạch theo dòng Excel, tiếp tục lập nhiều kế hoạch trên cùng file sau lưu, lưu bản nháp kế hoạch qua process death, màn hình chi tiết đơn hàng đầy đủ như Web. Không thay đổi các chức năng đó trong Laravel.
- Tích hợp scanner generic keyboard wedge/camera; chưa có adapter SDK hãng. Không cam kết phím quét hoạt động với mọi POS.

## 4. Chuẩn bị Laravel staging
1. Sao lưu mã nguồn và SQLite bằng phương pháp nhất quán. Tạo bản sao riêng cho staging; không dùng file DB sản xuất cho test.
2. Đảm bảo Laravel hiện tại hoạt động, HTTPS có chứng thư được Android tin cậy, `APP_KEY` và config session giữ nguyên theo môi trường. Không tắt xác minh TLS hoặc dùng HTTP.
3. Kiểm tra schema hiện có theo `database/sql/KIEM_TRA_SCHEMA_B2_B3_SAU_SUA.sql` và hướng dẫn gốc. Không chạy migration tạo users/schema mặc định trên database sản xuất. Nếu thiếu schema B2/B3, xử lý trên bản sao trước.
4. So sánh `routes/web.php` của hệ thống đang chạy với bản đính kèm. Chỉ merge GET route mới và copy `MobileOperationController.php`; không ghi đè các thay đổi Laravel khác. Không chạy `composer update` không cần thiết. Route mới dùng middleware auth, active.user, b3.request-id như B3 hiện có.
5. Kiểm tra `php artisan route:list --path=api/b3` và gọi các API thử nghiệm trước khi build. Chạy `php artisan test --filter=MobileOperationRecoveryTest` với database test. Các bài test tạo/xóa bảng, tuyệt đối không trỏ DB sản xuất.

## 5. Build APK trên Windows
1. Giải nén gói; trong Android Studio chọn **Open** thư mục `CatDay_DG-main/android` (không mở root Laravel).
2. Cài Android SDK Platform 35, Android SDK Build-Tools và JDK 17. Cần Internet truy cập Google Maven, Maven Central và Gradle Plugin Portal.
3. Do môi trường bàn giao không có Gradle nên **chưa có `gradlew.bat` và `gradle-wrapper.jar`**. Dùng Gradle 8.9 được cài sẵn, tạo wrapper từ thư mục android:
   ```powershell
   gradle wrapper --gradle-version 8.9
   ```
   Nếu Android Studio hỏi Gradle distribution, cấu hình local Gradle 8.9 hoặc tạo wrapper trước khi sync.
4. Tạo `android/local.properties` bằng Android Studio hoặc thiết lập `ANDROID_HOME` tới SDK. Không đưa đường dẫn local vào Git.
5. Cấu hình URL HTTPS staging bằng thuộc tính Gradle, ví dụ (thay tên miền bằng máy chủ thật):
   ```powershell
   .\gradlew.bat :app:assembleDebug -PCATDAY_SERVER_URL=https://staging.example.com
   ```
   Hoặc `powershell -ExecutionPolicy Bypass -File .\build-debug.ps1 -ServerUrl https://staging.example.com`.
   URL không có dấu slash cuối và không chứa credential/token. Có thể thêm `CATDAY_SERVER_URL=...` vào file Gradle properties của tài khoản phát triển để Android Studio dùng khi Run. Nếu để trống, đăng nhập bị chặn và thông báo cần cấu hình.
6. Nếu build thành công, APK debug nằm ở `android/app/build/outputs/apk/debug/app-debug.apk`. Cài thử qua USB/ADB hoặc cơ chế cài APK của hãng POS. Debug APK không phải bản production đã ký phát hành.
7. Chạy unit test Android: `.\gradlew.bat :app:testDebugUnitTest`. Kiểm tra Logcat, UI và quyền camera. Chưa có keystore phát hành; tạo và quản lý khóa bên ngoài repo sau khi nghiệm thu.

## 6. Kiểm tra đã chạy trong môi trường bàn giao
- Kotlin CLI 1.9.0: 25 kiểm tra thực thi cho `Rules.kt` (không cần Android SDK) — tất cả đạt. Log `android/docs/kotlin-rules-check.txt`.
- PHP standalone `tests/Standalone/simple_plan_test.php`: 14 kiểm tra — tất cả đạt. Log `android/docs/php-simple-plan-check.txt`.
- PHP lint cho route, controller và test mới: đạt. Log `android/docs/php-lint.txt`.
- Chưa chạy Gradle, JUnit Android, UI Compose, Laravel Feature test hoặc kiểm thử end-to-end. Android SDK/Gradle/Composer vendor và database thật không có, máy POS không kết nối, truy cập kho Gradle không khả dụng. Mã Android chưa được xác nhận biên dịch toàn bộ. Không kết luận APK sẵn sàng.

## 7. Tiêu chí bắt buộc trước khi dùng sản xuất
- Build APK thành công và đối chiếu UI với HTML đã duyệt trên đúng model POS, không tự thay đổi bố cục khi duyệt.
- Kiểm thử WH/Admin/Worker_WH, quyền sở hữu kế hoạch và đổi mật khẩu; không bypass quyền server.
- Kiểm thử QR thật cuộn chẵn/lẻ, nhiều quy cách, nhóm/đoạn có chiều dài trùng nhau, mã sai/không thuộc plan.
- Xác minh cuộn lẻ không gửi marker adjustment; cuộn chẵn ghi đúng số đầu/cuối, chiều tăng/giảm; kiểm tra DB trước/sau theo Laravel hiện tại.
- Kiểm thử hai POS thao tác đồng thời, mất Wi-Fi trước/sau commit, app bị kill, B2 hủy/sửa. Không được tạo giao dịch trùng; phải thống nhất cách xử lý trường hợp trạng thái UNKNOWN chưa giải quyết được.
- Nhập file ERP thật; cảnh báo kế hoạch đã tồn tại, snapshot tồn thay đổi, vật tư trùng mã theo dòng Excel, giữ dữ liệu khi đổi combobox, kiểm tra mọi card ẩn. Chốt các phần chưa chuyển như nêu mục 3.
- Kiểm chứng đăng nhập theo HTTPS, không lưu/ghi log mật khẩu, backup/rollback, cấu hình môi trường riêng; người dùng duyệt bản cuối. Chỉ sau đó mới ký và phát hành APK nội bộ.
