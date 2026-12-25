# Thiết kế: màn Xác nhận xuất kho gọn hơn và nhập nội dung QR bằng tay (Android)

Ngày 24/12/2026. Trạng thái: **đã duyệt 24/12**. Thay cho phần "B4-01, tiến độ" trong `2026-12-22-ton-co-dau-b2-b3-b4-design.md` (mục 7.3).

## 1. Mục đích

- Người xuất nhìn thẻ tiến độ là đếm được hàng thật: mấy sản phẩm, mấy cuộn lẻ, mấy cuộn chẵn. Chi tiết xem ở phần theo sản phẩm.
- Đầu đọc hỏng thì vẫn xuất kho được bằng cách nhập nội dung QR của tem.
- Màn bớt những phần không giúp gì cho việc xuất kho.

## 2. Quyết định

| # | Nội dung | Nguồn |
|---|---|---|
| 1 | Bỏ ô chọn "Kế hoạch xuất", chỉ còn ô "Tìm kế hoạch" | Người dùng |
| 2 | Tên khách hàng chuyển xuống thẻ "Tiến độ xuất kho" | Người dùng |
| 3 | Bỏ khu vực "Sẵn sàng quét QR", thay bằng ô nhập nội dung QR | Người dùng |
| 4 | Ba số dạng `kế hoạch/đã cắt (lấy)/đã xuất`, không có dòng chú thích. Xếp 3 cột ngang, số ở trên, tên ở dưới | Người dùng (câu 6, 11C; đổi sang cột ngang 24/12) |
| 5 | Dòng tổng đếm theo **mã sản phẩm**, dòng cuộn lẻ đếm theo **đoạn cắt ra** | Người dùng (câu 7, 8A) |
| 6 | Không có trong kế hoạch thì hiện `-/-/-` | Người dùng (câu 7, 9) |
| 7 | Dòng "Kế hoạch N kiện…" thay bằng một dòng hai nửa đều nhau: cuộn lẻ chờ xuất và cuộn chẵn chờ xuất | Người dùng (câu 10) |
| 8 | Bảng theo sản phẩm giữ nguyên như hiện tại | Người dùng (câu 12B) |
| 9 | Ô nhập nhận **đầy đủ** nội dung QR của tem, giải mã như quét QR; không đổi nghiệp vụ quét | Người dùng (câu 1) |
| 10 | Ô nhập chỉ hiện sau khi chọn kế hoạch | Người dùng đồng ý theo đề xuất 2A |
| 11 | Gõ **All** ở ô tìm kế hoạch thì hiện toàn bộ kế hoạch, không giới hạn. Từ khóa khác vẫn tối đa 100 | Người dùng (câu 3) |
| 12 | Không ghi dấu kiện nào nhập tay; không thêm/sửa cấu trúc cơ sở dữ liệu | Người dùng (câu 5) |

## 3. Màn hình

Ví dụ kế hoạch 2029, đã cắt đủ 4 đoạn, giả sử mới xuất đoạn 50 m:

```
‹  Xác nhận xuất kho                 ⋮
┌────────────────────────────────────┐
│ Tìm kế hoạch                       │
│ [ 2029                           ] │
└────────────────────────────────────┘
┌────────────────────────────────────┐
│ Nhập nội dung QR (khi đầu đọc lỗi)⌄│
└────────────────────────────────────┘
┌────────────────────────────────────┐
│ Tiến độ xuất kho                   │
│ Khách hàng: Minh Phát              │
│   2/2/1       4/4/1       -/-/-    │
│  Sản phẩm    Cuộn lẻ    Cuộn chẵn  │
│ ██████░░░░░░░░░░░░░░░░░░░░░        │
│ Cuộn lẻ chờ       Cuộn chẵn chờ    │
│ xuất: 3           xuất: -          │
│ ────────────────────────────────── │
│ Theo sản phẩm (2)   (như hiện tại) │
└────────────────────────────────────┘
[             QUÉT QR              ]
```

### 3.1. Cách tính

| Dòng | Kế hoạch | Đã cắt (lấy) | Đã xuất |
|---|---|---|---|
| Sản phẩm | số mã sản phẩm của kế hoạch | số mã đã cắt/lấy **đủ** | số mã đã xuất **đủ** |
| Cuộn lẻ | số đoạn cần cắt | số đoạn đã cắt | số đoạn đã xuất |
| Cuộn chẵn | số cuộn cần lấy | số cuộn đã lấy | số cuộn đã xuất |

- **"Đủ"** nghĩa là mọi cuộn lẻ và cuộn chẵn của mã đó. Kế hoạch 1987 có 1 mã, 7 đoạn, đã xuất 1 đoạn: dòng sản phẩm là `1/1/0`, dòng cuộn lẻ là `7/7/1`.
  Nếu tính "xuất một phần cũng là đã xuất" thì sẽ hiện `1/1/1` dù còn 6 đoạn trong kho.
- Nếu một mã có số đã làm lớn hơn kế hoạch thì phải xuất hết số đã làm mới là đủ.
- **Chờ xuất** = đã cắt (lấy) − đã xuất − thiếu sau kiểm kê, tính riêng cho cuộn lẻ và cuộn chẵn. Loại không có trong kế hoạch thì hiện `-`.
- Thanh xanh giữ cách tính hiện tại: số cuộn/đoạn đã xuất trên số cuộn/đoạn của kế hoạch.
- Cảnh báo cam "Thiếu sau kiểm kê" giữ nguyên, nằm dưới dòng chờ xuất.
- Tiến độ chưa cập nhật thì mọi số hiện `—` và có câu "Tiến độ chưa được cập nhật." như hiện tại.

### 3.2. Ô "Tìm kế hoạch"

- Gõ mã thì gợi ý kế hoạch có mã chứa chữ đã gõ, như hiện nay. Chưa gõ thì không hiện gì.
- Gõ **All** (không phân biệt hoa thường) thì hiện toàn bộ kế hoạch còn hàng chờ xuất, kèm tên khách hàng, để chạm chọn. Kế hoạch đã xuất hết không hiện, như ô chọn cũ.
- Gõ All rồi Enter không tự chọn kế hoạch nào; phải chạm vào một dòng.
- Bản sao thử không có mã kế hoạch nào chứa chữ "all", nên từ khóa này không đụng mã thật.
- Chọn xong, ô hiện mã kế hoạch đang chọn. Chạm lại để đổi kế hoạch.

### 3.3. Ô "Nhập nội dung QR"

**Nghiệp vụ quét QR đang chạy, giữ nguyên:**

1. Phải chọn kế hoạch và tiến độ đã cập nhật thì mới quét được.
2. Camera hoặc đầu đọc trả về nguyên chuỗi của tem. App gửi chuỗi đó cùng kế hoạch đang chọn lên `POST /api/b4/scan/resolve`.
3. Máy chủ giải mã chuỗi: đoạn cắt là `xuat;v1;le;…` đủ 10 phần, cuộn chẵn là `cuontp;…`. Rồi đối chiếu với lịch sử cắt/lấy: đúng kế hoạch, đúng mã, chiều dài, số đầu/cuối, cuộn nguồn và chưa xuất.
4. Đạt thì sang màn kiểm tra (B4-02), chưa ghi gì. Người dùng bấm XÁC NHẬN XUẤT KHO thì mới ghi.
5. Không đạt thì báo lỗi và ở lại màn này.

**Ô nhập là nguồn thứ ba của bước 2**, bên cạnh camera và đầu đọc:

- Người dùng nhập **đầy đủ** nội dung QR của tem rồi bấm Enter hoặc nút KIỂM TRA. App gọi đúng hàm mà camera đang gọi. Từ đó mọi bước như trên.
- Chỉ gõ số lot thì máy chủ báo "Mã QR xuất kho không hợp lệ.", đúng như quy tắc hiện nay. Không có gợi ý kiện.
- Nhập sai thì chữ vẫn còn trong ô để sửa. Đổi kế hoạch thì ô được xóa trắng.
- Ô chỉ hiện sau khi chọn kế hoạch và **thu gọn sẵn**, nhấn vào tiêu đề mới mở ra để nhập (người dùng đổi 24/12). Màn không tự đưa con trỏ vào ô, nên đầu đọc vẫn quét như cũ.
- Bấm QUÉT QR thì hình camera hiện giữa màn; tắt camera thì phần này biến mất.

Ví dụ nội dung đầy đủ của đoạn 100 m, 663 → 563, kế hoạch 981: `xuat;v1;le;174;TP.32401200;100;663;563;1267;981`

**Giới hạn cần biết:** tem do C# in có chữ tên sản phẩm, lot, chiều dài, kế hoạch và số đầu → số cuối, nhưng không in chuỗi QR đầy đủ. Hai phần trong chuỗi (số lịch sử cắt và số cuộn nguồn) không có trên mặt tem.
Vì vậy phải lấy chuỗi bằng cách khác, ví dụ dùng điện thoại đọc QR rồi chép lại; nhìn tem mà gõ thì không đủ.

## 4. Các cách làm ô nhập

| Cách | Đánh đổi | Kết quả |
|---|---|---|
| **A. Nhập đủ nội dung QR, đi chung đường quét** | Không đụng nghiệp vụ quét, không sửa máy chủ cho phần này. Người dùng phải có đủ chuỗi QR | **Người dùng chọn** |
| B. Gõ lot, gợi ý kiện để chạm chọn | Dễ dùng hơn khi tem hỏng, nhưng thêm một đường chọn kiện ngoài nghiệp vụ quét | Bỏ |

## 5. Phần cần sửa

**App Android**
- `B4State.kt`: các hàm tính ba dòng số và chờ xuất, tách khỏi giao diện để kiểm thử được.
- `AppModel.kt`: `goiYB4` hiểu từ khóa All. `resolveB4`, xác nhận và phục hồi không đổi.
- `MainActivity.kt`: `ExportMain` theo mục 3. Ô tìm ở màn Cắt/lấy dây không đổi.

**Máy chủ (Laravel)**
- `GET /api/b4/plans`: từ khóa `all` (không phân biệt hoa thường) thì trả toàn bộ kế hoạch còn chờ xuất. Từ khóa khác vẫn tối đa 100 như cũ. Bản sao thử có 117 kế hoạch còn chờ xuất. Đây là chỗ duy nhất sửa trên máy chủ.

**Không làm:** không thêm hay sửa cấu trúc cơ sở dữ liệu, không ghi dấu nhập tay, không đổi C#.

## 6. Kiểm thử

- **App**: cách tính ở mục 3.1 với kế hoạch 2029, 1987, 981, 123-test, kế hoạch có cả cuộn chẵn và cuộn lẻ, kế hoạch có kiện thiếu; từ khóa All viết hoa, thường, có khoảng trắng.
- **Máy chủ** (`:memory:`): có hơn 100 kế hoạch chờ xuất thì All trả đủ, từ khóa khác trả 100. Chạy lại toàn bộ test B4 hiện có để chắc nghiệp vụ quét không đổi.
- **Genymotion**, trên bản sao cơ sở dữ liệu: gõ All thấy đủ 117 kế hoạch; nhập đủ chuỗi QR vào đúng màn kiểm tra; nhập lot trần, chuỗi của kế hoạch khác, chuỗi của kiện đã xuất đều bị báo lỗi; xuất thử một kiện rồi xem số thay đổi.
- **Chưa kiểm được ở đây:** đầu đọc của máy POS thật.

## 7. Thứ tự cập nhật

Cài app và cập nhật máy chủ `192.168.4.12` trước sau đều được. Khi máy chủ chưa cập nhật, app mới vẫn chạy, chỉ là All hiện tối đa 100 kế hoạch.

## 8. Ngoài phạm vi

Màn kiểm tra trước khi xác nhận (B4-02), màn phục hồi, màn Cắt/lấy dây, nội dung tem in từ C#.

## 9. Bổ sung: ô nhập nội dung QR ở màn Cắt/lấy dây và Kiểm kê

Người dùng yêu cầu và duyệt giao diện 24/12: mọi màn quét QR đều có ô này, hiển thị và hoạt động như mục 3.3. Chỉ sửa app, không sửa máy chủ và cơ sở dữ liệu.

| # | Nội dung | Nguồn |
|---|---|---|
| 1 | Màn quét của Cắt/lấy dây (04) và của Kiểm kê (KK-03) giữ khung "Sẵn sàng quét QR", ô nhập nằm ngay trên khung | Người dùng (1A) |
| 2 | Kiểm kê đang bật "Quét từng tem", gõ tay tem `cuontp` có phần riêng của cuộn thì hỏi "Ghi cuộn này vào kiểm kê?" Có/Không rồi mới ghi. Lý do: mã này được ghi ngay, và máy chủ không kiểm tra phần riêng nên gõ nhầm sẽ đếm thêm cuộn không có thật | Người dùng (2A) |
| 3 | Kiểm kê ghi xong một cuộn gõ tay thì xóa chữ, ô vẫn mở, con trỏ rời ô để đầu đọc quét được ngay | Người dùng (3A) |
| 4 | Gõ tay mà sang màn "Không tìm thấy cuộn" thì bỏ qua sẽ quay lại với ô đang mở, còn nguyên mã để sửa | Người dùng (4A) |

- Mã quét bằng đầu đọc hoặc camera không bị hỏi lại, giữ nguyên như cũ.
- Con trỏ đang ở trong ô thì phím của đầu đọc đi vào ô, không quét chồng; chạm vào ô thì camera tắt.
- Rời màn quét theo cách khác mục 4 thì ô trống và thu gọn như màn xuất kho.

**Cách làm:** dùng chung một hàm `ONhapQr` cho ba màn. Các cách khác đã bỏ: chép ô thành ba bản riêng (sửa một nơi phải sửa ba nơi), tự đưa con trỏ vào ô khi mở màn (đầu đọc sẽ không quét được bình thường).
