# Thiết kế Danh sách kế hoạch cắt dây

## Hai bảng và các cột

Sau khi chọn mã kế hoạch hoặc bấm **Tìm toàn bộ kế hoạch**, bảng **Chưa/Đang thực hiện** mở sẵn và tải trang đầu. Bảng **Đã thực hiện** nằm bên dưới, thu gọn và tải trang đầu khi người dùng mở. Cả hai bảng có biểu tượng mở hoặc thu gọn ở bên phải tiêu đề.

Thứ tự cột của cả hai bảng là **STT**, **Mã kế hoạch**, **Tên sản phẩm**, **Lot**, **Tình trạng**, **SL cuộn chẵn**, **SL cắt lẻ**, **Chiều dài lấy**, **Số trước cắt**, **Số đã cắt**, **Số còn lại**. Mỗi bảng có phân trang riêng, 10 dòng mỗi trang. STT bắt đầu từ 1 trong từng bảng và tiếp tục qua các trang, nên dòng đầu trang 2 có STT 11. Trên điện thoại, người dùng có thể vuốt ngang để xem các cột.

## Quy tắc hiển thị

| Dòng công việc | Lot | Số trước cắt | Số đã cắt | Số còn lại |
| --- | --- | --- | --- | --- |
| Chờ cắt từ cuộn lẻ đã gán | Mã cuộn nguồn từ `TonCuonLe.MaCuon` | Cặp mốc hiện tại của cuộn nguồn | Trống | Trống |
| Chờ cắt từ cuộn chẵn chưa xác định cuộn nguồn | Trống | Trống | Trống | Trống |
| Đã cắt từ cuộn chẵn hoặc cuộn lẻ | Nguyên văn `LichSuCat.MaQuetThucTe` của lần cắt | `SoDauTruoc - SoCuoiTruoc` | `SoDauCat - SoCuoiCat` | `SoDauSau - SoCuoiSau` |
| Lấy nguyên cuộn | Trống | Trống | Trống | Trống |

Ô Lot của dòng đã cắt nhận toàn bộ nội dung QR đã lưu, giữ dấu phân cách, mô tả và các phần còn lại. Nếu nội dung vượt bề rộng ô, giao diện hiển thị dấu `…` ở cuối phần nhìn thấy. Giá trị đầy đủ được giữ trong ô. Nếu lịch sử thiếu QR hoặc thiếu một cặp mốc, ô tương ứng để trống. Mốc `0` hợp lệ và thứ tự hai mốc giữ theo dữ liệu đã lưu, kể cả chiều nghịch.

Mỗi lần cắt đã lưu tạo một dòng. Ví dụ cuộn `0 - 500` cắt 150 m rồi 100 m. Lần thứ nhất hiện `0 - 500`, `500 - 350`, `0 - 350`. Lần thứ hai hiện `0 - 350`, `350 - 250`, `0 - 250`.

Lấy nguyên cuộn giữ một dòng tổng hợp cho mỗi quy cách. Cần lấy 12 cuộn và đã lấy 3 thì bảng trên hiện **Đang thực hiện (3/12)** với **SL cuộn chẵn** là `12`. Khi lấy đủ `12/12`, dòng chuyển xuống bảng **Đã thực hiện**. Số cuộn cắt lẻ và chiều dài lấy giữ quy tắc hiển thị hiện tại.

## Phạm vi, thứ tự và cập nhật sau khi lưu

- Ô tìm theo mã và chế độ xem toàn bộ dùng các kế hoạch còn hiệu lực của tài khoản đang đăng nhập, kể cả kế hoạch đã hoàn tất. Khi chọn `814` trong dữ liệu của `CatDay1`, bảng trên báo hết việc và bảng dưới hiển thị lần cắt khi mở.
- Bảng trên ưu tiên **Đang thực hiện**, sau đó đến **Chưa thực hiện**, rồi sắp theo tên sản phẩm và mã kế hoạch như hiện tại. Bảng dưới sắp theo thời điểm thực hiện mới nhất trước. Với dòng lấy nguyên cuộn, dùng thời điểm lần lấy cuối cùng hoàn tất quy cách. Dùng khóa dòng để giữ thứ tự ổn định khi các giá trị sắp xếp trùng nhau.
- Khi đổi phạm vi, hai bảng trở về trang 1 và trạng thái mở ban đầu. Sau khi lưu, làm mới trang đang xem của bảng trên và lùi về trang cuối còn hợp lệ nếu cần. Nếu bảng dưới đang mở, làm mới trang của bảng đó. Nếu đang thu gọn, đọc dữ liệu mới vào lần mở tiếp theo.
- Nút quét QR dựa trên việc phạm vi đang chọn còn công việc hay không. Khi quét ở chế độ xem toàn bộ, máy chủ vẫn tìm công việc phù hợp trong các kế hoạch được giao, kể cả dòng ở trang chưa mở.

## Phương án tải dữ liệu

Hiện ứng dụng nhận toàn bộ dòng rồi phân trang trong trình duyệt. Thiết kế này chọn lọc theo bảng, sắp xếp và phân trang trên máy chủ để chỉ lấy tối đa 10 dòng cho trang người dùng yêu cầu. Dữ liệu chi tiết của bảng đã thực hiện được đọc khi người dùng mở bảng đó. Phương án giữ phân trang trong trình duyệt có thể tái sử dụng luồng hiện tại, nhưng vẫn tải toàn bộ dòng ngay từ đầu.

## Kiểm tra chấp nhận

- Với bản dữ liệu `CatDay1` đã đối chiếu, bảng trên có 2 dòng và bảng dưới có 7 dòng. Dòng 50 m của `123-test` hiện `0 - 384` ở **Số trước cắt**. Dòng 100 m đã cắt của cùng kế hoạch hiện `0 - 484`, `484 - 384`, `0 - 384`.
- Dòng đã cắt của `814` hiển thị mã cuộn và toàn bộ mô tả sau dấu chấm phẩy đúng theo QR đã lưu.
- Với dữ liệu đủ hơn 10 dòng mỗi bảng, kiểm tra trang 2 chỉ được yêu cầu khi bấm chuyển trang, STT bắt đầu từ 11 và trang hai bảng hoạt động độc lập.
- Kiểm tra công việc phù hợp với QR vẫn được tìm thấy khi dòng tương ứng ở trang chưa mở. Kế hoạch hoàn tất có thể tra theo mã và nút quét không bật khi phạm vi đã hết việc.
