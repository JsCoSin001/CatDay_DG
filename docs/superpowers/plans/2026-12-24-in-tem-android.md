# Kế hoạch làm: in tem trên Android (B3)

**Mục tiêu:** cắt xong tự in tem đoạn cắt, kết thúc cuộn in tem cuộn còn lại, in lại được từ tab "Đã thực hiện".
**Thiết kế:** `docs/superpowers/specs/2026-12-24-in-tem-android-design.md` (đã duyệt 24/12).
**Cách làm:** máy chủ thêm một đường chỉ đọc; app vẽ tem thành ảnh, xếp hàng, gọi thư viện iMin. Phần hàng chờ và quy tắc chữ không phụ thuộc Android để kiểm thử được.

## Ràng buộc
- Không sửa CSDL, không ghi dữ liệu khi in, không đổi nội dung QR, không đổi C#. Không commit khi chưa được yêu cầu.
- Viết tiếp lên các sửa đổi chưa commit trong thư mục, không ghi đè. Máy chủ cập nhật trước, app sau.

## Điểm dễ sai cần có test
1. Phục hồi giao dịch chạy hai lần cho cùng một lần cắt: chỉ in một tem.
2. Tem cuộn còn lại in lỗi, sau đó cắt tiếp cuộn đó: bỏ tem cũ vì số mét đã sai.
3. Máy in trả lời sau khi đã báo quá giờ: không đổi trạng thái tem khác.
4. Đăng xuất khi đang in: hàng chờ sạch, kết quả về muộn không hiện lại.
5. In lại tem vừa bị xuất kho: báo lý do của máy chủ, tải lại danh sách.

## Việc 1. Máy chủ: đường lấy tem và hai trường mới
- Sửa `WorklistPageRepository::displayRow` (thêm `history_id`, `da_xuat`), `ExecutionController::cutLabel(int $id)`, `ExportLabelDataService::forReprint(int $historyId, int $userId): array`, `routes/web.php` (`GET /api/b3/cuts/{id}/label`, `whereNumber`).
- Test `tests/Feature/B3/CutLabelTest.php`: lấy được; 404 không có / của người khác; 409 hết hiệu lực; 409 đã xuất; không ghi gì. `PlanWorklistPageTest`: hai trường mới.

## Việc 2. App: nội dung tem và hàng chờ
- `LabelData.kt`: `LabelPayload(loai, qr, ten, dai, dong, khach)` theo mẫu đã duyệt; `gioTem("2026-12-09 14:18:06") = "09/12/2026 14:18"`; `LabelPrintService.print(tem): String?` (null là in xong, chuỗi là câu báo lỗi).
- `InTem.kt`: `ViecIn`, `HangChoIn(scope, may, layTem, hanMs)` với `tuIn(token, viec)`, `inLai(khoa)`, `inTuThe(viec)`, `boCuon(khoa)`, `xoa()`.
- Test `InTemTest.kt`: thứ tự, lỗi rồi in lại, quá giờ, không in trùng, năm điểm dễ sai ở trên.

## Việc 3. App: vẽ tem
- `VeTem.kt`: `oQr(chuoi)`, `tachChuoi`, `catBot`, `VeTem.ve(tem): Bitmap` 800 × 384 chấm.
- Kiểm bằng vẽ thật (Robolectric, chỉ ở bản nháp) và đọc lại QR với dữ liệu thường, tên dài nhất, chuỗi dài nhất.

## Việc 4. App: máy in và giao diện
- `MayIn.kt`: `taoMayIn(context)`, `cauLoiMay(status)`, `MayInIMin`, `MayInThu` (bật bằng `CATDAY_MAY_IN_THU`, giả lỗi bằng file `loi.txt`).
- `AndroidManifest.xml`: `<queries>` cho `com.imin.printerservice`, thiếu thì Android 11 trở lên không nối được dịch vụ in.
- `AppModel.kt`: in ở `applyCut`, `finishReel`; `inLaiThe(r)`; xóa hàng chờ khi đăng xuất. `MainActivity.kt`: khung trạng thái, thẻ đỏ, nút IN LẠI TEM.

## Việc 5. Kiểm tra và ghi vào thư mục
- PHPUnit cả bộ so với kết quả trước khi sửa (đang có sẵn 70 test hỏng), test Kotlin, build APK thử, chạy app thật với Laravel thật trên bản sao CSDL test.
