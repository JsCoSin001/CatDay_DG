# Thiết kế: thông báo khi có kế hoạch cho người cắt (Android)

Ngày 23/12/2026. Người duyệt: Bill. Trạng thái: **đã duyệt 23/12 14:24** (bản 4: 12:59 mở xem là đã nhận; 13:17 giờ làm việc 4:00–22:00; 14:09 giờ thông báo đọc từ ConfigApp). Mô phỏng: https://claude.ai/artifact/DwVFNJWJBegcDFNxqoJanU

## 1. Mục đích

Kho lưu kế hoạch cho một người cắt (từ C# hoặc Android) thì máy TC21 của người đó tự kêu và rung, và nhắc lại đến khi người đó mở xem kế hoạch.

## 2. Quyết định của anh (23/12)

| # | Quyết định |
|---|---|
| 1 | Báo cả khi tắt màn hình hoặc đang dùng app khác. App chạy nền, định kỳ hỏi máy chủ; không dùng Firebase |
| 2 | Chỉ báo kế hoạch mới giao cho mình, kể cả chuyển từ người khác sang. Không báo khi sửa hoặc rút |
| 3 | Mỗi kế hoạch một thông báo riêng |
| 4 | Rung nhắc lại mỗi 10 phút, chỉ dừng khi kế hoạch đã nhận. **Đổi lúc 12:59:** bấm xem/mở kế hoạch là đã nhận, không có nút "Đã nhận" |
| 5 | Có trạng thái "đã nhận kế hoạch" |
| 6 | Đang quét/cắt dở: thông báo nổi tự tắt, giữ nguyên màn; kế hoạch vẫn là chưa nhận |
| 7 | Đang kiểm kê: giữ lại, tắt kiểm kê xong mới báo |
| 8 | Giữ đăng nhập chừng nào app còn chạy |
| 9 | Hỏi máy chủ mỗi 3 phút |
| 10 | **Bổ sung 13:17:** kho chỉ làm việc từ 4:00 đến 22:00 |
| 11 | **Bổ sung 14:09:** giờ thông báo lấy từ `ConfigApp`, `Ten = 'Notice_time'`, `GiaTri = '4:00-22:00'`. Đổi giờ thì sửa giá trị này, không sửa code. Không có dòng này thì không giới hạn giờ |
| 12 | **Đổi sau khi duyệt, 23/12:** màn Cắt/lấy dây không còn khung "Kế hoạch mới chưa nhận"; kế hoạch mới chỉ báo bằng thông báo. Số đếm ở màn chính giữ nguyên |
| 13 | **Bổ sung 24/12:** màn Cắt/lấy dây có thêm tab "KH mới" cạnh "Chưa/Đang" và "Đã thực hiện", chứa việc của các kế hoạch chưa xem; "Chưa/Đang" vẫn gồm cả kế hoạch chưa xem. Vào màn thì mặc định ở "Chưa/Đang" |
| 14 | **24/12:** bấm mở một thẻ của kế hoạch mới, ở tab nào trong hai tab trên, là đã xem cả kế hoạch đó |
| 15 | **24/12:** tab "KH mới" có pin số đỏ ở góc trên. Thẻ mới nền xanh nhạt, chấm đỏ nhỏ bên trái tên sản phẩm. Bản mẫu: https://claude.ai/artifact/Ce3n61onj4ETuJgPGpbSyi |
| 16 | **24/12:** bấm thông báo khi đang ở màn quét QR thì mở kế hoạch; cắt/lấy dây từ "Toàn bộ kế hoạch" cũng tính là đã xem |

**Cách hiểu câu 5:** "đã nhận" được lưu trong cơ sở dữ liệu chung (ai nhận, lúc nào), không chỉ trên máy. Nhờ vậy đổi máy không bị báo lại, và sau này C# hiển thị được.

## 3. Các cách lưu "đã nhận"

| Cách | Đánh đổi | Kết quả |
|---|---|---|
| **A. Bảng riêng `KeHoachDaNhan`** | Cần thêm một bảng và một trigger (đoạn lệnh cơ sở dữ liệu tự chạy) | **Đề xuất** |
| B. Thêm cột vào `KeHoach` | Mỗi lần ghi "đã nhận" làm tăng số phiên bản chung, nên người đang lập kế hoạch trên C# bị báo "Tiến độ hoặc tồn kho đã thay đổi" khi lưu | Bỏ |
| C. Chỉ lưu trên TC21 | Không sửa cơ sở dữ liệu, nhưng đổi máy là báo lại và kho không biết ai đã nhận | Bỏ, trái câu 5 |

## 4. Cơ sở dữ liệu

```sql
CREATE TABLE KeHoachDaNhan (
  KeHoach_ID   INTEGER NOT NULL REFERENCES KeHoach(id)     ON DELETE CASCADE,
  Users_id     INTEGER NOT NULL REFERENCES users(user_id)  ON DELETE CASCADE,
  ThoiGianNhan TEXT    NOT NULL,              -- giờ UTC, yyyy-MM-ddTHH:mm:ssZ
  PRIMARY KEY (KeHoach_ID, Users_id)
);
CREATE TRIGGER TR_KeHoachDaNhan_DoiNguoi AFTER UPDATE OF Users_id ON KeHoach
WHEN NEW.Users_id IS NOT OLD.Users_id
BEGIN DELETE FROM KeHoachDaNhan WHERE KeHoach_ID = NEW.id; END;
```

Trigger để kế hoạch chuyển sang người khác rồi chuyển lại vẫn được báo như mới.

Cùng file SQL thêm cấu hình giờ thông báo, bỏ qua nếu đã có:

```sql
INSERT INTO ConfigApp(Ten, GiaTri)
SELECT 'Notice_time', '4:00-22:00' WHERE NOT EXISTS (SELECT 1 FROM ConfigApp WHERE Ten = 'Notice_time');
```

Đã thử trên bản sao dữ liệu 23/12: ghi "đã nhận" không làm tăng phiên bản chung; lưu lại cùng người cắt vẫn giữ "đã nhận"; đổi người hoặc xóa kế hoạch thì dòng "đã nhận" tự mất.

Không chạy trên cơ sở dữ liệu thật trong đợt này. Áp trước vào `QLSX_v02_TEST.db`; chạy trên bản thật là bước riêng, chỉ làm khi anh yêu cầu.

## 5. Máy chủ (Laravel)

**`GET /api/b3/ke-hoach-chua-nhan`** trả về danh sách kế hoạch thỏa đủ: đang hoạt động, giao cho người đang đăng nhập, còn việc chưa làm, chưa có dòng trong `KeHoachDaNhan`. Mỗi kế hoạch có mã, khách hàng, số mặt hàng, giờ lập. Đang kiểm kê thì trả `dang_kiem_ke = true` và danh sách rỗng.

Phản hồi kèm giờ thông báo. Máy chủ đọc `Notice_time` ở mỗi lần hỏi, không lưu đệm:

| `GiaTri` | Kết quả |
|---|---|
| `4:00-22:00` (nhận cả `04:00 - 22:00`) | Chỉ báo từ 4:00 đến trước 22:00 |
| `22:00-6:00` (qua nửa đêm) | Báo từ 22:00 đến trước 6:00 hôm sau |
| Không có dòng `Notice_time`, hoặc giá trị trống | Không giới hạn |
| Sai định dạng, ví dụ `4h-22h`, `25:00-3:00`, hoặc hai giờ bằng nhau | Không giới hạn, đồng thời ghi cảnh báo vào nhật ký máy chủ. Thà báo ngoài giờ còn hơn mất thông báo |

**`POST /api/b3/ke-hoach/{id}/da-nhan`**: app tự gọi ngay sau khi mở kế hoạch thành công. Trong một giao dịch: kiểm tra kế hoạch còn hoạt động và còn giao cho người này, rồi ghi một dòng. Gọi hai lần vẫn một dòng, giữ giờ đầu tiên. Đã chuyển người khác thì từ chối: "Kế hoạch không còn giao cho bạn."

Kế hoạch đã làm xong tự ra khỏi danh sách dù người cắt chưa bấm xem.

**Tab "KH mới" (24/12).** `GET api/b3/worklist` nhận thêm `ke_hoach=12,15` để chỉ lấy việc của các kế hoạch đó (vẫn chỉ của người đang đăng nhập); mỗi dòng việc có thêm `ke_hoach_id`. Không đổi cơ sở dữ liệu. Máy chủ phải cập nhật cùng lúc với app: máy chủ cũ bỏ qua `ke_hoach` nên tab "KH mới" sẽ hiện mọi việc.

## 6. Android

**Chạy nền.** Sau khi đăng nhập, app bật một dịch vụ nền có dòng cố định "Đang chờ kế hoạch mới". Mỗi 3 phút hỏi máy chủ một lần, độc lập với thao tác trên màn hình.

| Tình huống | Hành vi |
|---|---|
| Kế hoạch chưa từng báo trên máy | Thông báo riêng, kêu và rung. App đang mở thì thêm thông báo nổi 3 giây |
| Còn kế hoạch chưa nhận sau 10 phút | Rung một lần chung cho tất cả, không rung riêng từng kế hoạch |
| Bấm thông báo hoặc nút "XEM" trên thông báo | Mở kế hoạch đó ở màn Cắt/lấy dây. Mở được thì tính là đã nhận, gỡ thông báo và ngừng nhắc |
| Tự chọn đúng kế hoạch đó trong ô tìm kế hoạch | Cũng là mở xem, tính là đã nhận. Chỉ mở "Toàn bộ kế hoạch" thì chưa tính |
| Bấm mở một thẻ việc của kế hoạch mới ở tab "KH mới" hoặc "Chưa/Đang" | Tính là đã nhận cả kế hoạch: mọi thẻ của nó hết dấu mới, số giảm 1, thông báo mất |
| Thẻ vừa xem trong tab "KH mới" | Ở lại để đọc tiếp, rời tab rồi vào lại mới mất. Có kế hoạch mới giao thêm thì tự thêm vào tab |
| Quét QR từ tab "KH mới" | Quét trong toàn bộ kế hoạch |
| Lưu cắt lẻ hoặc lấy nguyên cuộn của kế hoạch chưa xem | Lưu xong là đã nhận |
| Bấm thông báo khi đang ở màn quét QR | Mở kế hoạch đó, như khi ở màn Cắt/lấy dây |
| Bấm thông báo khi đang cắt dở (đã quét xong tem) | Giữ nguyên màn đang làm (câu 6). Kế hoạch chưa hiện ra nên vẫn là chưa nhận, thông báo còn trên thanh thông báo |
| Mở app nhưng không bấm vào kế hoạch | Vẫn là chưa nhận |
| Bấm xem khi mất mạng | Không mở được kế hoạch, vẫn là chưa nhận |
| Mở được nhưng gửi "đã nhận" bị lỗi mạng | Ngừng nhắc trên máy, tự gửi lại ở lần hỏi sau |
| Người cắt gạt bỏ thông báo | Lần nhắc sau hiện lại |
| Kế hoạch bị rút, xóa hoặc làm xong | Thông báo tự mất, không kêu |
| Mất mạng | Dòng cố định ghi "Mất kết nối máy chủ". Vẫn nhắc các kế hoạch đã biết |
| Phiên đăng nhập bị máy chủ từ chối | Báo "Đăng nhập lại để nhận kế hoạch", dừng hỏi |
| Đăng xuất, vuốt tắt app hoặc khởi động lại máy | Dừng. Phải đăng nhập lại mới nhận tiếp |

Chưa nhận vẫn cho cắt bình thường, vì anh chỉ yêu cầu nhắc, không yêu cầu chặn.

**Giờ thông báo** (giờ Việt Nam) lấy theo máy chủ, không viết cứng trong app. App nhớ giá trị gần nhất để dùng khi mất mạng. Với `4:00-22:00`, từ 22:00 đến trước 4:00:

- Không báo kế hoạch mới, không kêu, không rung nhắc. Dòng cố định ghi "Ngoài giờ làm việc, báo lại từ 4:00".
- Đúng 4:00 hỏi máy chủ ngay, rồi báo và rung mọi kế hoạch chưa nhận, gồm kế hoạch lập trong đêm và kế hoạch còn lại từ hôm trước. Nhịp 3 phút và 10 phút chạy lại từ đó.
- Lần nhắc rơi vào sau 22:00 (ví dụ 21:55 cộng 10 phút) chuyển sang 4:00.
- Phiên đăng nhập hết hạn sau 120 phút không có yêu cầu. Để giữ đúng câu 8, ngoài giờ app gửi một yêu cầu im lặng mỗi 60 phút; không kêu, không rung.
- Chỉ áp dụng cho thông báo. Xem kế hoạch, lập kế hoạch và cắt ngoài giờ vẫn được như hiện nay.

Sửa `Notice_time` thì máy nhận giờ mới sau tối đa 3 phút nếu đang trong giờ, tối đa 60 phút nếu đang ngoài giờ. Không phải cài lại app hay khởi động lại máy chủ. Không giới hạn giờ thì app hỏi 3 phút một lần suốt ngày đêm.

**Quyền trên máy.** Lần đăng nhập đầu, Android hỏi cho phép thông báo (Android 13 trở lên) và cho phép chạy nền không hạn chế pin. Quyền pin là bắt buộc: không có nó, khi máy nằm yên tắt màn hình, Android ngắt mạng của app và chỉ cho báo thức tối đa 9 phút một lần, nên không giữ được nhịp 3 phút. Nếu quyền thông báo bị tắt, màn Cắt/lấy dây hiện thẻ cam (màn 6).

**Giao diện** theo mô phỏng: màn 1 khóa màn hình; màn 2 đã bỏ (câu 12); màn 3 thông báo nổi khi đang cắt; màn 4 bấm thông báo, kế hoạch mở ra; màn 5 số đếm ở màn chính; màn 6 máy tắt thông báo.

## 7. File

**Mới, cần anh cho phép:**
1. `database/sql/Migration_ThongBaoKeHoach_20261223.sql`
2. `tests/Feature/B3/KeHoachDaNhanTest.php`
3. `android/.../ThongBaoKeHoach.kt`: dịch vụ nền, thông báo và quy tắc nhắc
4. `android/.../ThongBaoKeHoachTest.kt`
5. Bản thiết kế này và bản kế hoạch thực hiện trong `docs/superpowers/`

**Sửa:** `PlanController.php`, `PlanRepository.php`, `routes/web.php`, `CreatesFactoryFlowSchema.php` (bảng cho test), `AppModel.kt`, `MainActivity.kt`, `AndroidManifest.xml`. Phần kết nối máy chủ chuyển từ màn hình sang cấp ứng dụng để dịch vụ nền dùng chung phiên đăng nhập.

## 8. Ngoài phạm vi

- C# hiển thị "đã nhận": dữ liệu có sẵn từ đợt này, màn hình C# làm riêng nếu anh cần.
- Báo khi app đã tắt hẳn; báo cho người lập kế hoạch; chặn cắt khi chưa nhận.

## 9. Kiểm tra

- **Máy chủ:** đúng người mới thấy; chuyển người, chuyển lại; làm xong; gọi hai lần; kế hoạch không còn của mình; đang kiểm kê; từng dạng giá trị `Notice_time` ở mục 5.
- **Android (tự động):** kế hoạch nào là mới, khi nào nhắc lại, gạt thông báo, bấm xem khi đang cắt dở, mất mạng, gửi lại "đã nhận", kiểm kê, các mốc 3:59, 4:00, 21:59, 22:00, khung giờ qua nửa đêm, không giới hạn, đổi giờ khi đang chạy.
- **Trên TC21 thật, cần anh làm:** tắt màn hình để yên 1 giờ vẫn báo; để máy qua đêm, 4:00 vẫn báo và không phải đăng nhập lại; mức hao pin một ca; chuông và rung đủ nghe trong xưởng. Chưa làm bước này thì chưa kết luận được là báo ổn định khi tắt màn hình.

## 10. Rủi ro

- **Pin:** giữ máy thức để hỏi mỗi 3 phút sẽ hao pin hơn hiện nay; chưa đo. Nghỉ từ 22:00 đến 4:00 giúp giảm bớt; nếu bỏ `Notice_time` thì không còn phần giảm này.
- **Kế hoạch cũ:** lần đầu chạy, kế hoạch cũ chưa làm xong sẽ báo hết. Bản sao 23/12: CatDay1 có 1, CatDay2 có 4.
- **Triển khai:** máy chủ phải có bảng mới trước khi cài bản app mới.

Nguồn về giới hạn chạy nền: [Doze](https://developer.android.com/training/monitoring-device-state/doze-standby), [loại dịch vụ nền](https://developer.android.com/develop/background-work/services/fgs/service-types).
