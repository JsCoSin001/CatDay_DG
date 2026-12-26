# Sửa Android 26/12: bộ lọc, in tem khi cắt, thông báo nổi, số mét xuất kho

Anh Bill duyệt giao diện 1A, 2A, 3B, 4B (10:46) và trả lời 10 câu hỏi (10:59) ngày 26/12/2026.

## 1. Bộ lọc ở màn Cắt/lấy dây
- Thẻ "Bộ lọc" thu gọn, nằm giữa thẻ tìm kế hoạch và các tab. Bốn ô: số kế hoạch, lot, người cắt/lấy, ngày. Bỏ trống thì như cũ.
- Các ô kết hợp "và"; số kế hoạch và lot khớp một phần. Lot chỉ so phần lot của tem (`cuontp;<lot>;<dài>;<mã>`, `<lot>; <tên>`).
- Người cắt/lấy: chỉ Admin, Wh thấy ô này và chỉ xem (không quét, cắt, in lại). Máy chủ trả 403 `VIEW_FORBIDDEN` cho người khác.
- Một ngày: ngày kế hoạch ở KH mới và Chưa/Đang, ngày cắt/lấy ở Đã thực hiện.
- Luôn lọc trong toàn bộ kế hoạch; bỏ lọc thì về kế hoạch đang xem; chọn kế hoạch thì bỏ lọc. Giữ khi quét và cắt, mất khi rời màn.
- Cuộn chẵn chưa lấy chưa có lot nên không hiện khi lọc theo lot, có dòng nhắc "Các cuộn chẵn chưa lấy sẽ không có trong danh sách". Cuộn chẵn đã lấy tìm qua LichSuLayCuon, TTCuonDay, TTNhapKhoTP, TTThanhPham.MaBin.
- API: `GET /api/b3/worklist` thêm `so_kh`, `lot`, `ngay` (YYYY-MM-DD), `nguoi` (mã hoặc `all`); `GET /api/b3/nguoi-cat`. Dòng việc trả thêm `nguoi_cat`, `ngay`. Không đổi database.
- App báo rõ khi máy chủ còn bản cũ (dòng việc không có `nguoi_cat`).

## 2. Cắt lẻ và in tem
- Ô "Cắt toàn bộ theo kế hoạch" trên nút LƯU VÀ TIẾP, tích sẵn, cuộn mới tích lại. Máy không có đầu in thì không có ô này.
- Tích: mỗi lần cắt chỉ in tem xuất; hết đoạn của nhóm trên cuộn thì hỏi, chỉ có nút OK, IN TEM. Kết thúc cuộn sớm thì hỏi Có/Không.
- Bỏ tích: hỏi Có/Không sau mỗi lần cắt.
- Câu hỏi chờ tem xuất in xong. Tem xuất lỗi thì chờ in lại được hoặc bấm BỎ QUA. Cuộn còn 0 m thì không hỏi.

## 3. Thông báo nổi
- Dưới header 8 dp, trượt và nảy, vạch đếm giờ, chạm để tắt, xếp nhiều nhất 2. Thành công 2,5 giây, còn lại 4 giây.
- Sửa 11:19: "Chưa in được tem" không nổi mà nằm trong màn Cắt/lấy dây và Cắt lẻ, đứng yên dưới header để in lại được ngay; mỗi tem lỗi có IN LẠI và BỎ QUA.
- Giữ trong màn hình: cảnh báo ở màn Phục hồi giao dịch (và nhật ký lỗi lúc đăng nhập), dòng đỏ dưới ô nhập sai, thẻ "Máy đang tắt thông báo".

## 4. Xác nhận xuất kho
- Số mét "Chiều dài xuất (thực tế)" từ 36 lên 44.

## 5. Giảm lề tem (12:52)
- Đo trên máy thật: trái 7, phải 10, trên 7, dưới 5 mm. Giấy 58 mm, đầu in 48 mm nên trên và dưới luôn trống 5 mm mỗi bên; từ đầu in tới vạch xé khoảng 6 mm nên bên trái luôn trống chừng đó.
- Nội dung sát bốn mép ảnh 720 × 384; `DAY_GIAY` từ 120 xuống 64 (15 xuống 8 mm). Dự kiến: trái 6, phải 2, trên 5, dưới 5 mm. Cỡ mã QR không đổi, viền trắng của mã là lề giấy.

## 6. Bố cục tem mới (chốt 15:05)
- Thứ tự: tên sản phẩm căn giữa trọn hàng trên; mã QR cạnh số mét và các dòng thông tin (căn trái, cùng một cột); khách hàng; chuỗi QR.
- Tên: một dòng cỡ 46 tới 34, không vừa thì hai dòng cỡ 34, quá hai dòng thì "…". Trong 2.927 tên mã TP của database nghiệm thu, 2.925 tên vừa một dòng, không tên nào bị cắt.
- Mã QR cạnh 185 chấm (23 mm) trên mọi tem, ô lệch nhau tối đa 1 chấm.
- Số mét tới cỡ 100 (tên một dòng), khoảng 76 (tên hai dòng). Dòng thông tin cỡ 33 tới 36.
- Tem CUỘN CÒN LẠI bỏ dòng "Cắt lần cuối", còn Mốc, Lot, Người cắt.
- Tên khách hàng chữ thường, cùng cỡ với nhãn "Khách hàng:", dài quá thì "…".
