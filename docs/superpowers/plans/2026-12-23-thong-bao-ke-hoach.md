# Kế hoạch thực hiện: thông báo khi có kế hoạch cho người cắt

> **Cho người làm:** dùng superpowers:executing-plans, làm lần lượt từng việc, test trước. Đánh dấu `- [x]` khi xong.

**Mục tiêu:** kho giao kế hoạch thì TC21 của người cắt tự kêu, rung và nhắc 10 phút một lần đến khi người đó mở xem.

**Cách làm:** Laravel có thêm một đường đọc và một đường ghi, lưu "đã nhận" ở bảng riêng. Trên Android, mọi quy tắc nằm trong lớp thuần `TheoDoi` (test bằng JVM, nhận giờ từ ngoài); dịch vụ nền chỉ gọi mạng, phát thông báo theo kết quả của `TheoDoi`. Giao diện đọc cùng một `StateFlow`.

**Bản thiết kế:** `docs/superpowers/specs/2026-12-23-thong-bao-ke-hoach-design.md` (duyệt 23/12 14:24).

## Ràng buộc chung

- Không chạy gì trên `QLSX_v02.db`; test PHP dùng `:memory:`, thử đầu cuối dùng bản sao của `QLSX_v02_TEST.db`.
- Không thêm thư viện, không thêm file ngoài danh sách ở mục 7 bản thiết kế.
- Chữ, chú thích, tên hàm mới bằng tiếng Việt. minSdk 26, targetSdk 35.
- `AndroidManifest.xml` đang có sửa đổi chưa commit của việc cài TC21: giữ nguyên, chỉ thêm phần mới và chỉ commit phần mới.
- Mốc test trước khi sửa: `tests/Feature/B3` 209 test, 2 lỗi, 66 hỏng (có sẵn); Unit 68 test, 1 lỗi, 1 hỏng (có sẵn). Không được thêm mục hỏng mới.

## Trọng tâm khi rà

1. Mở kế hoạch đúng lúc đang hỏi máy chủ: phản hồi cũ về sau không được làm kế hoạch hiện lại (Việc 3).
2. Đúng 4:00 mà mất mạng: vẫn báo các kế hoạch đã biết (Việc 3).
3. Đồng hồ máy bị chỉnh lùi: vẫn hỏi và nhắc, không im lặng (Việc 3).
4. Bấm thông báo khi app đang tải hoặc chưa đăng nhập: không mất lần bấm (Việc 5).
5. Đăng xuất rồi đăng nhập người khác: không báo kế hoạch của người trước (Việc 4, 5).

---

### Việc 1: File SQL

**File:** tạo `database/sql/Migration_ThongBaoKeHoach_20261223.sql`; tạo `tests/Feature/B3/KeHoachDaNhanTest.php` (test tự chạy file SQL này, nên không phải sửa `CreatesFactoryFlowSchema.php`).

**Cho việc sau:** bảng `KeHoachDaNhan(KeHoach_ID, Users_id, ThoiGianNhan)`, trigger `TR_KeHoachDaNhan_DoiNguoi`, dòng `ConfigApp.Notice_time`.

- [x] Test chạy chính file SQL trên schema test: `test_migration_chay_hai_lan` (một dòng `Notice_time` = `4:00-22:00`; giá trị đã sửa thành `5:00-21:00` không bị ghi đè); `test_doi_nguoi_xoa_da_nhan` (lưu lại cùng người giữ dòng, đổi người mất dòng, xóa kế hoạch mất dòng).
- [x] RED, viết SQL trong một giao dịch, GREEN.

### Việc 2: Máy chủ

**File:** sửa `PlanRepository.php`, `PlanController.php`, `routes/web.php`; test trong `KeHoachDaNhanTest.php`.

**Cho việc sau:**
- `GET /api/b3/ke-hoach-chua-nhan` → `{success, dang_kiem_ke: bool, gio_bao: {tu: phút, den: phút}|null, ke_hoach: [{id, ma_ke_hoach, khach_hang, so_mat_hang, lap_luc: "yyyy-MM-ddTHH:mm:ssZ"|null}]}`, xếp theo `id` tăng.
- `POST /api/b3/ke-hoach/{id}/da-nhan` → `{success:true}` hoặc 409 `PLAN_NOT_ASSIGNED` "Kế hoạch không còn giao cho bạn."
- `PlanRepository::chuaNhan(int $userId): array`, `ghiDaNhan(int $planId, int $userId): void`, `gioBao(): ?array`, `static docGioBao(string $giaTri): ?array`.

- [x] Test: chỉ người được giao thấy; kế hoạch HUY, đã xong, không giao ai, đã nhận thì không có; chuyển đi rồi chuyển lại thì có lại; gọi hai lần một dòng, giữ giờ đầu; của người khác, đã hủy, không tồn tại → 409, không ghi; đang kiểm kê → `dang_kiem_ke` true, danh sách rỗng; chưa đăng nhập → 401; đổi `Notice_time` có hiệu lực ngay lần hỏi sau.
- [x] Test giờ: `4:00-22:00` → 240, 1320; `04:00 - 22:00` như trên; `22:00-6:00` → 1320, 360; `0:00-24:00` nhận; không có dòng, trống → null, không cảnh báo; `4h-22h`, `25:00-3:00`, `4:60-5:00`, `4:00-4:00` → null và có cảnh báo trong nhật ký.
- [x] RED, viết (dùng lại điều kiện "còn việc" của `activeIncompletePlans`, ghi qua `B3Transaction`), GREEN; chạy lại nhóm B3, KiemKe so với mốc. Commit.

### Việc 3: Quy tắc báo và nhắc trên Android

**File:** tạo `ThongBaoKeHoach.kt`, `ThongBaoKeHoachTest.kt`.

**Cho việc sau:**
```kotlin
data class KeHoachMoi(val id: Long, val ma: String, val khach: String, val soMatHang: Int, val lapLuc: String)
data class GioBao(val tu: Int, val den: Int)            // phút trong ngày, giờ Việt Nam
data class PhanHoi(val kiemKe: Boolean, val gio: GioBao?, val keHoach: List<KeHoachMoi>)
enum class KetNoi { TOT, MAT_MANG, HET_PHIEN }
data class Viec(val bao: List<KeHoachMoi>, val nhac: Boolean)
data class TheoDoi(...) {
  fun trongGio(luc: Long): Boolean
  fun canHoi(luc: Long): Boolean          // 3 phút trong giờ, 60 phút ngoài giờ, ngay khi vừa vào giờ
  fun nhanPhanHoi(p: PhanHoi, luc: Long): TheoDoi
  fun matMang(luc: Long): TheoDoi
  fun hetPhien(): TheoDoi
  fun mo(id: Long): TheoDoi               // vào choGui, rời chuaNhan
  fun daGui(id: Long): TheoDoi
  fun nhip(luc: Long): Pair<TheoDoi, Viec> // quyết định báo, nhắc
  fun cho(luc: Long): Long                 // mili giây tới việc kế tiếp
  fun dongCoDinh(luc: Long): String
}
fun docPhanHoi(j: JSONObject): PhanHoi
fun chuLap(lapLuc: String, luc: Long): String  // "Lập 08:15"; khác ngày: "Lập 09/12 14:35"
```
- [x] Test theo mục 9 bản thiết kế, mỗi tình huống ở mục 6 một test, thêm ba dòng đầu của "Trọng tâm khi rà".
- [x] RED, viết, GREEN. Commit.

### Việc 4: Dịch vụ nền

**File:** `ThongBaoKeHoach.kt` (dịch vụ và `PhienLamViec`), `Api.kt`, `AndroidManifest.xml`.

**Cho việc sau:** `PhienLamViec` (cấp tiến trình): `api`, `user`, `theoDoi: StateFlow<TheoDoi>`, `appDangMo`, `keHoachVuaBao: SharedFlow<List<KeHoachMoi>>`, `batDau(ctx)`, `dangNhap(ctx, user)`, `dungLai(ctx)`, `moKeHoach(id)`; `EXTRA_KE_HOACH` trong Intent.

- [x] Dịch vụ `specialUse`, `START_NOT_STICKY`; một vòng lặp gửi `choGui` → hỏi → `nhip` → phát thông báo → chờ `cho()`. Trong giờ giữ máy thức; ngoài giờ thả ra và dùng báo thức.
- [x] Hai kênh: "Kế hoạch mới" (hiện nổi khi tắt màn hình hoặc ở app khác) và "Kế hoạch mới khi đang mở app" (không che thông báo nổi của app); kênh yên lặng cho dòng cố định.
- [x] Đăng xuất, vuốt tắt app: dừng, gỡ thông báo, xóa phiên. Build được. Commit cùng Việc 5.

### Việc 5: Giao diện

**File:** `AppModel.kt`, `MainActivity.kt`, `KiemKeState.kt` (thêm màu xanh dương cho `MucBao`).

- [x] `AppModel` dùng `PhienLamViec.api`; `xemKeHoach(id)` chỉ chuyển màn khi đang ở 02 hoặc 03, đang bận hoặc chưa đăng nhập thì nhớ lại để mở sau; `choosePlan(id)` thành công thì tính đã nhận.
- [x] Màn 03: khung "Kế hoạch mới chưa nhận (n)", 3 dòng, "Xem thêm n kế hoạch", nút XEM; thẻ cam khi máy tắt thông báo. Màn 02: số đếm đỏ. Hỏi quyền thông báo rồi quyền pin sau đăng nhập.
- [x] Build, test JVM. Commit.

### Việc 6: Kiểm tra và bàn giao

- [x] Chạy file SQL trên bản sao `QLSX_v02_TEST.db`; chạy Laravel thật trên bản sao đó, chạy app thật (Robolectric, chỉ trong bản nháp) với máy chủ đó: báo, nhắc, gạt, xem, bấm khi đang quét, giao lại, rút, mất mạng, gửi lại, kiểm kê, hết giờ, 4:00, hết phiên, đăng xuất.
- [x] Toàn bộ PHPUnit so với mốc; toàn bộ test JVM; build APK đúng khóa ký và địa chỉ máy chủ.
- [x] Ghi về máy anh, commit trên `ton-co-dau-dot-1-3`, không push, không gộp.
- [ ] Anh thử trên TC21 theo mục 9 bản thiết kế.

### Việc 7 (24/12): Tab "KH mới"

**File:** `WorklistPageRepository.php`, `PlanController.php`, `AppModel.kt`, `MainActivity.kt`, `ThongBaoKeHoach.kt`, `PlanWorklistPageTest.php`, `ThongBaoKeHoachTest.kt`.

- [x] Máy chủ: lọc `ke_hoach`, trả `ke_hoach_id`; test trước, viết sau.
- [x] Android: tab và pin số, thẻ mới, mở thẻ là đã xem, bấm thông báo ở màn quét, lưu cắt/lấy là đã xem (quyết định 13–16).
- [x] PHPUnit so với mốc, test JVM, chạy app thật (Robolectric, chỉ trong bản nháp) với Laravel thật trên bản sao CSDL thử.
- [ ] Anh thử trên Genymotion hoặc TC21.
