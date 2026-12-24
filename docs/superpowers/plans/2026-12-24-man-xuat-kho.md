# Kế hoạch làm: màn Xác nhận xuất kho

**Mục tiêu:** làm đúng `docs/superpowers/specs/2026-12-24-man-xuat-kho-design.md` (đã duyệt 24/12).
**Cách làm:** làm trong một phiên, viết test trước, không commit khi chưa được yêu cầu.

## Ràng buộc chung

- Không thêm/sửa cấu trúc cơ sở dữ liệu. Không đổi `scan/resolve`, `confirm`, `recovery/status`, `resolveB4`, `confirmB4`, `recoverB4`.
- Test PHP chỉ chạy trên `:memory:` bằng `vendor/bin/phpunit`; không chạy `artisan`.
- Từ khóa khác All: vẫn tối đa 100 kế hoạch. All: không giới hạn.

## Điểm dễ sai cần có test hoặc bấm thử

- All viết thường, hoa, có khoảng trắng hai đầu.
- Mã đã làm vượt kế hoạch thì chưa được coi là xuất đủ.
- Mã có cả cuộn chẵn và cuộn lẻ, mới xuất đủ một loại thì chưa đủ.
- Nhập QR sai thì chữ còn trong ô; đổi kế hoạch thì ô trắng.
- App mới gặp máy chủ cũ: All hiện danh sách đang có, không báo "Không tìm thấy".

## Việc 1. Máy chủ: All không giới hạn

- Sửa: `app/Repositories/B4/ExportRepository.php`, `app/Services/B4/ExportService.php`. Test: `tests/Feature/B4/ExportPlanTest.php`.
- [x] Test `test_all_lay_toan_bo_tu_khoa_khac_van_toi_da_100`: hơn 100 kế hoạch chờ xuất; `q=''` và `q=B4_QA` trả 100; `q=all`, `ALL`, ` All ` trả đủ. Chạy, phải trượt.
- [x] `summaries(string $q, bool $tatCa=false): array`; `ExportService::plans` nhận ra từ khóa. Chạy lại, phải đạt.

## Việc 2. App: cách tính

- Sửa: `B4State.kt`, `Rules.kt`. Test: `B4StateTest.kt`, `RulesTest.kt`.
- [x] `data class BaSo(keHoach:Int,daLam:Int,daXuat:Int)`, `chu():String`; `PlanSummary.sanPham`, `.cuonLe`, `.cuonChan: BaSo`, `.choXuatLe`, `.choXuatChan: String`; `Rules.laTatCa(chu:String):Boolean`.
- [x] Test: 2029 → `2/2/1`, `4/4/1`, `-/-/-`, chờ `3` và `-`; 1987 → `1/1/0`, `7/7/1`; 123-test → `1/0/0`, `2/1/0`; có cả hai loại; có kiện thiếu; vượt kế hoạch.

## Việc 3. App: màn hình

- Sửa: `AppModel.kt` (`goiYB4`), `MainActivity.kt` (`OGoiY`, `ExportMain`, ô nhập QR).
- [x] Ô nhập gọi `m.resolveB4(raw)` như camera. Bỏ ô chọn, bỏ khu vực "Sẵn sàng quét QR", thẻ tiến độ theo mục 3.

## Việc 4. Kiểm tra

- [x] PHPUnit B4 + KiemKe, test Android, cài Genymotion.
- [x] Bấm thử theo mục 6 của thiết kế, chụp ảnh.
