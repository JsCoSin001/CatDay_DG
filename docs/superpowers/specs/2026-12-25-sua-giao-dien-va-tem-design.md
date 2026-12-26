# Sửa giao diện Android và tem đoạn cắt (25/12/2026)

Chỉ sửa app Android. Không sửa máy chủ, không sửa cơ sở dữ liệu.

## Mục đích
Người cắt dùng iMin Swift 2 Ultra thao tác ít bước hơn, luôn thấy bước đang cần làm, và tem ngắn hơn, dễ đọc hơn.

## Đã chốt
| Mục | Quyết định |
|---|---|
| Quyền xuất kho | 1A: giữ nguyên nhóm Admin và Wh |
| Biểu tượng mũi tên | Chưa chốt. Đang dùng tạm mẫu B, tự vẽ trong hàm `MuiTen` |
| Quét QR lỗi | 3B: quét bằng camera hoặc đầu đọc thì về màn Cắt/lấy dây và báo lỗi; gõ tay thì ở lại, giữ mã đã gõ |
| Thẻ SỐ CUỐI SAU CẮT | 4A: tự cuộn đến thẻ sau khi chọn chiều dài |
| Tô vàng | 26/12: tô ô nhập và nút chọn đang cần làm, thẻ để trắng (thay cho 5A tô cả thẻ); nút xác nhận không tô |

## Giao diện
- Đăng nhập: nhớ tên của lần đăng nhập thành công gần nhất, không lưu mật khẩu. Có tên sẵn thì con trỏ vào ô mật khẩu.
- Cắt/lấy dây: thẻ tìm kiếm thu gọn sau khi chọn kế hoạch, chạm để mở lại.
- Thông số cuộn dây: con trỏ vào "Nhập số cuối"; Số đầu và Số cuối lớn hơn; "Chiều dài còn lại" đổi thành "Chiều dài dây" (chỉ màn này).

## Lỗi đăng nhập lần đầu
Apache đóng kết nối rảnh sau 5 giây, app gửi yêu cầu tiếp theo vào kết nối đã đóng. `Api.kt` không giữ kết nối rảnh nữa.
Phương án không chọn: bật tự gửi lại của OkHttp, vì có thể ghi trùng một lần cắt.

## Tem đoạn cắt
- Bỏ dòng "Ngày xuất" và giá trị. Giá trị tăng một cỡ chữ. Giảm khoảng trống quanh chiều dài.
- Lề trên và dưới trong tem còn một nửa. Tem dài 90 mm (trước 100 mm).
- Tem "CUỘN CÒN LẠI" dùng chung khung mới, vẫn giữ "Cắt lần cuối" và "Người cắt".
- Đoạn giấy đẩy thêm sau tem (`DAY_GIAY`) giữ nguyên.

## Thông báo nổi (chốt 1A, 2B, 3A)
- Cách mép dưới header 8 dp, đo theo header thật nên đúng cả khi máy đặt cỡ chữ lớn.
- Trượt từ trên xuống và nảy nhẹ một nhịp (0,42 giây); hết giờ thì trượt ngược ra và mờ dần (0,2 giây).
- Thời gian đọc giữ nguyên, tính từ lúc đứng yên. Thông báo mới thay thông báo cũ và chạy lại hiệu ứng.
- Thông báo lỗi chuyển động giống các loại khác.

## Chưa kiểm tra
In, camera và đầu đọc trên máy Swift thật.
