# Thiết kế: in tem đoạn cắt và cuộn còn lại trên Android (B3)

Ngày 24/12/2026. Trạng thái: **đã duyệt 24/12**.

- Mô phỏng đã duyệt: https://claude.ai/artifact/R99yKjvkkwM4HcnDkTRn6T
- Mẫu tem đoạn cắt đã duyệt: `mau-4-ban-4.png` (100 × 50 mm)

## 1. Mục đích

- Cắt xong đoạn nào có tem đoạn đó ngay tại chỗ, không phải sang máy tính in bằng C#.
- Khi đầu đọc hoặc mã QR hỏng, người dùng nhìn tem gõ lại được chuỗi `xuat;v1;le;…` vào ô "Nhập nội dung QR" ở màn Xác nhận xuất kho.
- Cuộn còn lại cất vào kho có tem ghi đúng số mét.

**Máy dự kiến:** iMin Swift 2 Ultra (I24M01), Android 13, in nhiệt cuộn 58 mm.

## 2. Quyết định

| # | Nội dung | Nguồn |
|---|---|---|
| 1 | Tem đoạn cắt khổ 100 × 50 mm, mẫu 4 bản 4 | Người dùng |
| 2 | In nguyên chuỗi QR thành dòng chữ, không cắt bớt | Người dùng (1A đầu tiên) |
| 3 | Kế hoạch, mốc, khách hàng quá dài thì thêm `…`; **Lot luôn hiện đủ** | Người dùng |
| 4 | Nhãn "Ngày xuất" in **giờ cắt** | Người dùng đã duyệt mẫu sau khi được báo |
| 5 | Tự in khi máy chủ xác nhận đã lưu, có nút IN LẠI | Người dùng (câu 1A) |
| 6 | Máy in lỗi thì hiện thẻ đỏ, không chặn cắt tiếp | Người dùng (câu 2A) |
| 7 | In lại đoạn bất kỳ từ tab "Đã thực hiện" | Người dùng (câu 3B) |
| 8 | Đoạn đã xuất kho không in lại được trên Android | Người dùng (câu 4A) |
| 9 | In một tem cuộn còn lại khi kết thúc cuộn, nếu còn dây | Người dùng (câu 5B) |
| 10 | Mỗi đoạn 1 tem; lấy nguyên cuộn không in; máy không có đầu in thì ẩn phần in; không có khách hàng thì in `—` | Đề xuất đã báo, người dùng không sửa |
| 11 | Chỉ làm trên Android và Laravel, không đổi C# | Người dùng |

## 3. Cách hoạt động

### 3.1. Tự in sau khi cắt

1. Người dùng bấm LƯU VÀ TIẾP. Máy chủ lưu và trả kết quả như hiện nay, có sẵn dữ liệu tem.
2. App chỉ in khi kết quả là **đã lưu**. Chưa xác định được kết quả thì không in.
3. Dưới dòng "Đã lưu lần cắt … m" hiện "Đang in tem…", rồi "Đã in tem đoạn … m" kèm nút IN LẠI.
4. Không phải chờ in xong mới được cắt tiếp. Tem in lần lượt theo thứ tự cắt.

**Mất mạng lúc lưu:** app vào màn Phục hồi như hiện nay. Khi máy chủ xác nhận đã lưu thì mới in. Lần mất mạng trước đó chưa in gì nên không bị in hai tem.

### 3.2. Máy in lỗi

Thẻ đỏ hiện ở màn Cắt lẻ và màn Cắt/lấy dây, liệt kê từng tem chưa in, mỗi tem một nút IN LẠI.

| Trường hợp | Câu báo |
|---|---|
| Hết giấy | Máy in hết giấy. |
| Nắp mở | Nắp máy in đang mở. |
| Đầu in nóng | Đầu in quá nóng. Chờ máy nguội. |
| Không gọi được máy in | Không kết nối được máy in. |
| Quá 10 giây không có trả lời | Chưa rõ tem đã in chưa. Xem máy in trước khi bấm IN LẠI. |
| Máy chủ không tạo được dữ liệu tem | Chưa chuẩn bị được dữ liệu tem. |

- App **không tự in lại**, vì có thể ra hai tem giống nhau. Chỉ in lại khi người dùng bấm.
- Hàng chờ chỉ nằm trong bộ nhớ. Tắt app hoặc đăng xuất thì thẻ đỏ mất. Đoạn cắt in lại được ở tab "Đã thực hiện".
- Trường hợp cuối bảng: nút IN LẠI hỏi máy chủ dữ liệu tem theo đường ở mục 4.2.

### 3.3. Kết thúc cuộn

- In tem "CUỘN CÒN LẠI" khi rời cuộn **sau ít nhất một lần cắt** mà còn dây: bấm KẾT THÚC CUỘN, bấm nút quay lại, hoặc cắt hết các đoạn của nhóm.
- Vào cuộn rồi thoát mà chưa cắt thì không in. Cuộn hết dây thì không in.
- Mã QR là mã cuộn đang dùng, nên tem cũ trên cuộn vẫn quét được.
- **Giới hạn:** tem này không in lại được sau khi tắt app. Khi đó dùng tiếp tem cũ của cuộn, chỉ số mét trên tem cũ là không đúng.

### 3.4. In lại từ tab "Đã thực hiện"

- Mở thẻ đoạn cắt, bấm IN LẠI TEM. App hỏi máy chủ dữ liệu mới nhất rồi in. Xong hiện thông báo nổi "Đã in lại tem".
- Đoạn đã xuất kho: thay nút bằng "Đã xuất kho, không in lại".
- Vừa bị xuất kho hoặc hoàn tác trong lúc đang xem: máy chủ từ chối, app báo "Không in lại được" kèm lý do và tải lại danh sách.
- Thẻ lấy nguyên cuộn không có nút.

## 4. Phần cần sửa

### 4.1. Máy chủ: danh sách "Đã thực hiện"

`WorklistPageRepository`: mỗi đoạn cắt trả thêm `history_id` (số lịch sử cắt) và `da_xuat` (đã xuất kho). Thẻ lấy nguyên cuộn thì `history_id` để trống.

### 4.2. Máy chủ: đường lấy dữ liệu tem

`GET /api/b3/cuts/{id}/label`, **chỉ đọc**, dùng lại `ExportLabelDataService::forSavedCut`. Trả `label_data.export_segment` cùng dạng với lúc cắt.

| Kiểm tra | Mã lỗi | Câu báo |
|---|---|---|
| Đoạn không còn, hoặc thuộc kế hoạch không giao cho người này | 404 `CUT_NOT_FOUND` | Không tìm thấy đoạn cắt. |
| Kế hoạch không còn hiệu lực | 409 `PLAN_NOT_ACTIVE` | Kế hoạch không còn hiệu lực. |
| Đoạn đã xuất kho | 409 `CUT_EXPORTED` | Đoạn này đã xuất kho. |

Hai trường hợp ở dòng đầu báo giống nhau để không lộ đoạn của người khác.

### 4.3. App Android

| Phần | Việc |
|---|---|
| `LabelData.kt` | Đổi các dòng chữ của tem theo mẫu đã duyệt |
| `InTem.kt` (mới) | Hàng chờ in và trạng thái từng tem, tách khỏi giao diện để kiểm thử được |
| `VeTem.kt` (mới) | Vẽ tem thành ảnh đen trắng theo mục 5 |
| `MayIn.kt` (mới) | Nối với thư viện iMin; máy khác thì báo không có đầu in |
| `AppModel.kt`, `MainActivity.kt` | Gọi in sau khi lưu, khi kết thúc cuộn; khung trạng thái, thẻ đỏ, nút IN LẠI TEM |

**Hai thư viện mới:**
- `com.github.iminsoftware:IminPrinterLibrary` (hãng iMin, tải từ jitpack.io). Dùng để ra lệnh in và đọc trạng thái máy in.
- `com.google.zxing:core` (Google). Dùng để tạo mã QR; app hiện chỉ có thư viện đọc QR.

**Nhận biết máy có đầu in:** theo tên hãng của thiết bị là iMin. Zebra TC21 và Genymotion không có, nên ẩn phần in.

**Chạy thử khi chưa có máy:** thêm tùy chọn lúc build `CATDAY_MAY_IN_THU`, mặc định tắt. Bật lên thì app coi như có máy in và lưu ảnh tem vào thư mục của app, để anh bấm thử trên Genymotion.

### 4.4. Không làm

Không sửa cơ sở dữ liệu, không ghi lại ai đã in, không đổi nội dung mã QR, không đổi nghiệp vụ cắt hay xuất kho, không đổi C#.

## 5. Mẫu tem

Vẽ ngang 800 × 384 chấm (8 chấm = 1 mm), xoay 90 độ rồi in. Cạnh 50 mm chỉ in được 48 mm, chừa mỗi bên 1 mm.

| Phần | Vị trí (chấm) | Cỡ chữ |
|---|---|---|
| Mã QR, mức sửa lỗi M | trái 24, trên 28; mỗi ô 7 chấm, QR lớn hơn 33 ô thì 6 chấm | |
| Tên sản phẩm | bên phải QR 28 chấm, trên 18; tối đa 2 dòng | 32 đậm, dài thì nhỏ dần |
| Chiều dài | giữa tên sản phẩm và dòng Mốc | 60 đậm; tên 2 dòng thì 52 |
| Bốn dòng thông tin | từ 154, mỗi dòng 33 | nhãn 20, nội dung 24 đậm |
| Khách hàng | giữa hai vạch 296 và 340 | nhãn 22, tên 26 đậm |
| Chuỗi QR | dưới vạch 340 | 26 đậm đều nét, nhỏ dần đến 17; vẫn không đủ thì xuống 2 dòng sau dấu `;` |

| | Tem đoạn cắt | Tem cuộn còn lại |
|---|---|---|
| Bốn dòng | Mốc, Kế hoạch, Lot, Ngày xuất | Mốc, Lot, Cắt lần cuối, Người cắt |
| Dòng giữa | Khách hàng | Dải đen chữ trắng "CUỘN CÒN LẠI" |
| Mã QR và dòng cuối | Chuỗi `xuat;v1;le;…` | Mã cuộn, ví dụ `E1-266028/4-07-00` |

Chữ trên máy thật dùng phông có sẵn của Android, nên nét chữ khác ảnh mẫu một chút. Bố cục và quy tắc không đổi.

## 6. Các cách nối máy in

| Cách | Đánh đổi | Kết quả |
|---|---|---|
| **A. App tự vẽ cả tem thành ảnh, máy chỉ in ảnh** | Đúng mẫu đã duyệt, tiếng Việt không lỗi, đổi loại máy in chỉ sửa một file. Phải tự tạo mã QR | **Đề xuất** |
| B. Dùng lệnh vẽ tem của iMin | Không cần thư viện tạo QR, nhưng bố cục phụ thuộc máy. Tài liệu hãng có chỗ ghi phần này chỉ hỗ trợ dòng Swan 2 | Bỏ |
| C. In qua máy chủ hoặc C# | Không cần thư viện mới, nhưng tem ra ở máy khác, dễ dán nhầm | Bỏ |

## 7. Kiểm thử

- **Máy chủ** (cơ sở dữ liệu tạm trong bộ nhớ): lấy được tem; đã xuất kho; kế hoạch của người khác; kế hoạch hết hiệu lực; đoạn không tồn tại; danh sách có đủ hai trường mới; đọc xong không có gì thay đổi. Chạy lại các test B3 và B4.
- **App:** thứ tự in; lỗi rồi in lại; quá giờ; không in khi chưa rõ đã lưu; điều kiện in tem cuộn còn lại; ẩn, hiện nút.
- **Tem:** vẽ với dữ liệu thường, tên dài nhất và chuỗi dài nhất; đọc lại mã QR từ ảnh; Lot không bao giờ có `…`.
- **Genymotion:** bật máy in thử, đi hết 6 tình huống của mô phỏng.
- **Phải có Swift 2 Ultra mới kiểm được:** in decal có khe hở, tem có dừng đúng khe, độ đậm, quét bằng camera, các mã lỗi máy in, thay cuộn giấy.

## 8. Rủi ro và thứ tự cập nhật

- **Chưa chắc máy in được decal có khe.** Tài liệu hãng chưa thống nhất. Nên in thử trước khi mua số lượng nhiều. Nếu không được, phần ở mục 4 vẫn dùng lại, chỉ sửa `MayIn.kt`.
- Tem nhiệt phai khi gặp nắng, nóng.
- `AppModel.kt`, `MainActivity.kt` và `WorklistPageRepository.php` đang có sửa đổi khác **chưa commit** trong thư mục. Phần này viết tiếp lên trên, không ghi đè.
- Cập nhật **máy chủ trước, app sau**. App cũ chạy bình thường với máy chủ mới. App mới gặp máy chủ cũ thì vẫn tự in khi cắt, chỉ ẩn nút IN LẠI TEM.

## 9. Đổi sang giấy cuộn liền (anh Bill chốt 25/12)

Máy Swift 2 Ultra thật dùng giấy cuộn liền rộng 50 mm, xé tay, không phải tem rời 100 × 50 mm có khe. Mục này thay phần giấy ở mục 5, 7 và 8; mẫu tem, nội dung QR và cách hoạt động giữ nguyên.

- `MayIn.kt` dùng chế độ giấy cuộn (`setPrinterMode(0)`), in cả ảnh tem dài 100 mm bằng `printBitmap`, rồi đẩy thêm `DAY_GIAY` để xé không phạm vào tem.
- Tài liệu iMin ghi trái nhau mã nào của `onPrintResult` là in được, nên app coi đó là đã in xong rồi đọc `printerStatus` để biết có lỗi không.
- Cần kiểm trên máy thật: đoạn đẩy giấy, độ đậm, tem có lệch mép, các mã lỗi.
