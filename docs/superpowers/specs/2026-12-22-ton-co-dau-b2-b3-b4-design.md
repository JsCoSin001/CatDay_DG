# Thiết kế đợt 1–3: tồn cuộn chẵn có dấu cho B2, B3 và chỉnh B4

Ngày: 22/12/2026. Người duyệt: Bill. Trạng thái: **chờ duyệt**.

Căn cứ (theo thứ tự ưu tiên): quyết định mới nhất của chủ dự án (21–22/12) → bản bàn giao C#
`docs/superpowers/handoff/2026-12-21-android-b1-b5-kiem-ke-handoff.md` (mục 3, 5, 6) và
`docs/superpowers/specs/2026-12-11-b1-b5-design.md` mục TK09 (AD02, AD03, AD05) → tài liệu gốc 16/12.
Mã C# tham chiếu: `DG_TonKhoBTP_v02/Database/Kho/TonKho/TonKhoCoDau.cs` (nhánh `duyet-kiem-ke-va-bat-tat-co`, chỉ đọc).

## 1. Mục đích

Android và Laravel phải báo **cùng một con số tồn** với ứng dụng C#. Hiện ba chỗ trong Laravel tự tính tồn cuộn chẵn
theo cách riêng, lệch với C# khi có phiếu kiểm kê, số cuộn âm hoặc dữ liệu chuyển lẻ bất thường:

| Chỗ | Lệch hiện tại |
|---|---|
| B2 lập kế hoạch rút gọn (`SimplePlanRepository::inventory`) | Lọc `SoCuon>0` (bỏ phiếu kiểm kê âm), lặng lẽ bỏ nguồn bất thường, gom theo chiều dài chứ không theo Lot |
| B3 cắt/lấy (`InventoryRepository::eligibleFullSources`) | Kẹp từng nguồn về 0, chế độ `strict` ném lỗi, đếm chuyển lẻ bằng `COUNT(*)` lịch sử (đếm trùng), tìm Lot bằng `instr` |
| B4 xác nhận xuất (`ExportRepository`, `ExportService`) | Chiều dài khác kế hoạch bị coi là dữ liệu hỏng (AD02); snapshot không bắt được C# hủy rồi xác nhận lại (AD03); tiến độ thiếu mẫu số (AD05); còn ghi `GhiChuXuatKho` |

## 2. Mục tiêu, ngoài phạm vi, điều cấm

**Mục tiêu**
- Một lớp PHP dùng chung chép đúng công thức của `TonKhoCoDau.cs`; B2 và B3 chỉ đọc tồn qua lớp này.
- B4: AD02, AD03, AD05; ghi chú xuất luôn NULL.

**Ngoài phạm vi đợt 1–3** (làm ở đợt sau): tồn hiệu lực sau kiểm kê cho B4 (đợt 4); kiểm kê backend và Android
(đợt 5–6); AD01 chiều dài cắt thực tế và AD06 (đợt 7); cổng sản xuất 5–6 (đợt 8). Cuộn lẻ ở B2/B3 giữ nguyên cách tính.

**Điều kiện trước khi chạy**: câu SQL của C# đọc cột `TTNhapKhoTP.LoaiNhapKho`, cột này do
`Migration_KiemKe_20261217.sql` thêm vào. CSDL dùng cho Laravel đợt 1–3 phải đã áp migration đó (C# nhánh hiện tại cũng cần).
Bản sao thử `real-b4-test - Copy.db` đã áp. Bản `real-b4-test.db` chưa áp thì câu đọc tồn báo lỗi thiếu cột.

**Điều cấm (từ quy định của anh)**
- Không đổi cấu trúc CSDL trong đợt này (không cần migration). Không bỏ trigger, khóa ngoại, chỉ mục.
- Không chạy ứng dụng hay test trên CSDL thật; `.env` đang trỏ `D:/Database/QLSX_v02.db` nên không chạy lệnh artisan nào dùng `.env`.
- Mỗi lần ghi là một giao dịch, kiểm tra lại trong giao dịch, kiểm tra số dòng bị ảnh hưởng.
- Không tự thiết kế giao diện: phần Android cần đổi màn hình phải mô phỏng cho anh duyệt trước (mục 7).

## 3. Các cách đã cân nhắc

| Cách | Mô tả | Đánh đổi | Kết quả |
|---|---|---|---|
| **A** | Một lớp PHP `TonKhoCoDau` chép nguyên SQL và quy tắc của C#; ba repository gọi lớp này | Thêm 1 lớp + 1 file test; sau này C# đổi công thức thì chỉ sửa một chỗ | **Anh chọn 22/12** |
| B | Sửa SQL tại chỗ trong từng repository | Ít file mới nhưng ba bản sao công thức sẽ lệch nhau dần | Bỏ |
| C | Tạo VIEW trong CSDL dùng chung | Phải có migration trên CSDL chung, C# không dùng VIEW này | Bỏ |

File mới đã được anh cho phép: `app/Services/TonKho/TonKhoCoDau.php`, `tests/Unit/TonKho/TonKhoCoDauTest.php`
và chính tài liệu này.

## 4. Lớp dùng chung `App\Services\TonKho\TonKhoCoDau`

### 4.1. Khóa Lot

- `layKhoaLot(?string $maBin): string` chép đúng `LayKhoaLot` (C# dòng 52):
  bỏ đầu/cuối **chỉ** bốn ký tự `' '`, `"\t"`, `"\n"`, `"\r"` (PHP phải gọi `trim($s, " \t\n\r")`, không dùng `trim` mặc định vì nó bỏ cả `\0` và `\x0B`);
  nếu vị trí `/` đầu tiên > 0, lấy tiền tố trước `/`; nếu tiền tố có `-` và `-` cuối cùng không nằm ở ký tự cuối thì trả phần sau `-` cuối cùng; ngược lại trả chuỗi đã bỏ khoảng trắng.
  `/` và `-` là ký tự ASCII nên cắt theo byte của UTF-8 vẫn đúng.
- Hằng `KHOA_LOT_SQL` chép **nguyên văn** `KhoaLotSql` (C# dòng 46, gồm cả `MaBinDaCatSql`, `TienToLotSql`), bí danh bảng `tp`.
- Mọi chỗ tìm cuộn chẵn theo QR trong B3 đổi từ `instr(TP.MaBin,'-mã/')` hoặc `TP.MaBin = ?` sang `KHOA_LOT_SQL = mã quét`
  (mã ở trường thứ hai của QR `cuontp`, đã bỏ khoảng trắng hai đầu như hiện nay). **Không** áp `layKhoaLot` lên mã quét:
  quy tắc đang có (test `test_matching_is_delimited_and_never_uses_full_mabin_as_a_legacy_fallback`) là quét nguyên MaBin
  `E7-264772/4-01-00` thì không được nhận. Ví dụ khác biệt với cách cũ: MaBin `X-1/Y-123/Z` có Lot là `1`; cách cũ vẫn khớp khi quét mã `123`.

### 4.2. Đọc nhóm tồn

- Hằng `NGUON_TON_CHAN_SQL`: phần truy vấn từng nguồn bên trong `NhomTonChanSql` (C# dòng 102), chép nguyên văn:
  `TTCuonDay` ⋈ `TTNhapKhoTP` ⋈ `TTThanhPham`, `tp.NhapKho=1 AND tp.Temp=0 AND cd.SoDau IS NULL AND cd.SoCuoi IS NULL`,
  đã lấy = tổng `LichSuLayCuon.SoLuong` theo nguồn, số reel liên kết và số reel đã chuyển lẻ (đếm reel **khác nhau** có lịch sử
  `LichSuCat.LoaiNguon='CUON_CHAN'`, nối theo cả `TTCuonDay_ID` và `TTThanhPham_ID`) chỉ tính khi `cd.SoCuon>0`,
  cờ nguồn thường âm = `SoCuon<0 AND LoaiNhapKho<>'KIEM_KE'`. Thêm cột `cd.id`, `tp.id`, `tp.MaBin` và các cột ngày mà B3 đang dùng để xếp FIFO (`NK.NgayNhapKho`, `NK.DateInsert`, `CD.Ngay`, `CD.DateInsert`).
  Không lọc `SoCuon>0`, không kẹp về 0 từng nguồn.
- `docNguonTonChan(PDO $db, ?int $sanPhamId): array` trả từng nguồn.
- `docNhomTonChan(PDO $db, ?int $sanPhamId): array<NhomTonChan>` gom các nguồn theo (SanPhamId, Lot, ChieuDai) giống
  `GROUP BY` của C#. Test bắt buộc: tổng từng nguồn = kết quả của chính câu `NhomTonChanSql` gốc chạy trên cùng dữ liệu.
- `NhomTonChan`: sanPhamId, lot, chieuDai, nhap, daLay, daChuyenLe, soReelLienKet, coNguonThuongAm;
  `mauThuanChuyenLe()` = soReelLienKet ≠ daChuyenLe; `ton()` = null nếu mâu thuẫn, ngược lại nhap − daLay − daChuyenLe (có thể âm).

### 4.3. Pool và khả dụng

- `tinhPoolTheoQuyCach(array $nhom)`: khóa (SanPhamId, ChieuDai); `tinhPoolTheoSanPham(array $nhom)`: khóa SanPhamId.
- `TonPool`: thucTe (tổng có dấu của các nhóm không mâu thuẫn), coMauThuan, coNhomAm, canhBao (danh sách chuỗi).
  Cộng nhóm theo `CongNhom` (C# dòng 200): nhóm mâu thuẫn → coMauThuan, không cộng số, thêm cảnh báo
  "Lot … quy cách … m: mâu thuẫn chuyển lẻ (… reel liên kết nguồn chẵn nhưng … reel có lịch sử cắt từ cuộn chẵn), không công bố số tồn.";
  nhóm âm → cộng vào, coNhomAm, cảnh báo "tồn thô âm (… cuộn)"; nguồn thường âm → cảnh báo. Nội dung cảnh báo chép đúng chữ của C#.
- `tinhKhaDung(int $thucTe, int $datTruoc, bool $coMauThuan = false): array{thucTe,datTruoc,khaDung,thieu}`:
  khả dụng = max(0, thực tế − đặt trước); thiếu = max(0, đặt trước − max(0, thực tế)); có mâu thuẫn → khả dụng 0, thiếu = đặt trước.
- Không chép `DocKetQuaKiemKeHieuLuc` (thuộc đợt 4).
- Lớp nhận `PDO` của giao dịch đang chạy (`DB::connection()->getPdo()` trong `B3Transaction`), không tự mở giao dịch.

## 5. Đợt 1 — B2 lập kế hoạch rút gọn

`SimplePlanRepository::inventory($product)` phần cuộn chẵn:
- Đọc `docNhomTonChan($db, $product)` → `tinhPoolTheoQuyCach`. Mỗi chiều dài trả: `actual` = pool.thucTe (có thể âm),
  `reserved` (giữ nguyên câu SQL đặt trước hiện có: phần lấy nguyên còn thiếu + nhóm cắt chẵn chưa xong của kế hoạch ACTIVE),
  `available`, `shortage` theo `tinhKhaDung(..., coMauThuan)`, thêm `has_conflict`, `warnings`.
- Chiều dài ≤ 0 hoặc > `SimplePlanRules::MAX` vẫn không được đưa ra để lập kế hoạch như hiện nay.
- `snapshot` của mỗi chiều dài băm từ danh sách nhóm (mọi trường) + đặt trước, thay cho danh sách nguồn cũ.
- Khi lưu (`SimplePlanService`), trong giao dịch: tính lại, so snapshot, từ chối nếu số cuộn yêu cầu > khả dụng;
  pool mâu thuẫn thì khả dụng 0 nên luôn bị từ chối, thông báo kèm cảnh báo của pool.
- Phần cuộn lẻ của B2 giữ nguyên.

Ví dụ: nhập 49, đã lấy 4 → thực tế 45. Đặt trước 80, thực tế 70 → khả dụng 0, thiếu 10.

## 6. Đợt 2 — B3 cắt và lấy nguyên

`InventoryRepository` đọc tồn qua lớp chung; bỏ chế độ `strict` và bỏ kẹp về 0. Hàm chặn `eligibleFullSourcesForTake` giữ nguyên.
- **Tồn để kiểm tra** (`fullActualForProduct`): pool theo (sản phẩm, quy cách). Trước khi lấy/cắt từ cuộn chẵn,
  trong giao dịch: `tinhKhaDung(pool.thucTe, đặt trước, pool.coMauThuan).thieu > 0` → từ chối.
  Thay cho phép so `actual < reserved` hiện tại ở `ExecutionService` (dòng ~48 và ~88) và `ScanContextService` (dòng ~50).
- **Nhóm của tem quét**: nhóm (sản phẩm, Lot của tem, quy cách) phải có `ton()` khác null và > 0; nhóm mâu thuẫn →
  từ chối với mã mới `TON_MAU_THUAN` (409) và nội dung cảnh báo của nhóm.
- **Chọn nguồn để ghi `TTCuonDay_ID`** (FIFO, giữ thứ tự ngày hiện có): trong nhóm đó, nguồn đầu tiên có `SoCuon > 0`
  và phần còn của chính nó (SoCuon − đã lấy − đã chuyển lẻ) > 0. Vì tổng phần còn các nguồn bằng tồn nhóm, nhóm dương thì luôn có nguồn như vậy.
  Ví dụ: nguồn A nhập 10 đã lấy 6, phiếu kiểm kê B −3 → nhóm còn 1; lấy 1 cuộn ghi vào A; lấy thêm bị chặn vì nhóm còn 0.
- Đếm chuyển lẻ theo số reel khác nhau (như C#), không đếm số dòng lịch sử.
- Tìm theo tem dùng khóa Lot (mục 4.1) cho `fullMaBinsByCode`, `fullByMaBin`, `fullActualForMaBin`, `fifoFullSourceFor*`, `fullProductIdsForMaBin`.
  `QrResolver` giữ kiểm tra "một mã khớp nhiều sản phẩm"; `stock_revision` băm từ nhóm và nguồn mới.
  Riêng lần gọi `fullByMaBin($raw)` để nhận ra `PLAIN_QR_IS_FULL_REEL` giữ so khớp **nguyên** MaBin, để mã cuộn lẻ trùng
  một Lot ngắn không bị báo nhầm là cuộn chẵn (đề xuất của tôi).
- **Thứ tự kiểm tra và mã lỗi** (đề xuất của tôi): ngay lúc quét (`QrResolver`) và lại lúc ghi, kiểm nhóm của tem trước:
  mâu thuẫn → `TON_MAU_THUAN`; tồn nhóm ≤ 0 → `INSUFFICIENT_FULL_STOCK`. Sau đó mới kiểm pool: pool có mâu thuẫn ở Lot khác →
  cũng `TON_MAU_THUAN`, nội dung liệt kê cảnh báo của pool (có tên Lot); pool thiếu so với đặt trước → `STALE_DATA` như hiện nay.
- Sửa kèm (lỗi cùng file, đúng quy định kiểm tra số dòng): `ExecutionService` gọi `updatePartial` khi cắt cuộn lẻ
  phải kiểm tra đúng 1 dòng bị ảnh hưởng, nếu không thì hủy giao dịch với `STALE_DATA`. Đây là đề xuất của tôi.

## 7. Đợt 3 — B4 xác nhận xuất

### 7.1. Backend

- **AD02**: bỏ `d.ChieuDaiCanCat=ls.ChieuDaiCat` khỏi `valid_lineage` của `PARTIAL` và `qc.ChieuDai1Cuon=cd.ChieuDai_1cuon` khỏi `WHOLE`.
  Trả thêm `planned_length_m` (kế hoạch) bên cạnh `length_m` (thực tế) và `length_mismatch`. Giữ mọi kiểm tra còn lại:
  đúng kế hoạch, nguồn, sản phẩm, NhapKho/Temp, mốc `|SoDau−SoCuoi| = ChieuDaiCat`, QR, sổ `B3ThaoTac`, cờ xuất.
  Kiểm tra QR lấy nguyên khớp nguồn (`str_contains(source_code,'-'.ma_bin.'/')`, `candidate()`) đổi thành: khớp nếu
  **hoặc** quy tắc cũ **hoặc** khóa Lot mới (`layKhoaLot(source_code) = ma_bin` của QR). Lần lấy cũ ghi theo quy tắc cũ
  vẫn hợp lệ, lần lấy mới theo khóa Lot cũng hợp lệ; nếu chỉ giữ quy tắc cũ, một kiện sai sẽ làm `summary()` của cả kế hoạch báo lỗi (đề xuất của tôi).
- **AD03**: snapshot chống dữ liệu đổi sau khi quét.
  - `resolve` trả thêm `revision` = `B3PhienBanDuLieu.GiaTri` của khóa `SOURCE:<TTCuonDay_ID>` (lấy nguyên) hoặc
    `REEL:<TonCuonLe_ID>` (đoạn cắt), thiếu dòng thì 0. Trigger có sẵn tăng số này mỗi khi C# hay Laravel sửa dòng
    `LichSuLayCuon`/`LichSuCat`, kể cả xác nhận hoặc hủy xuất, nên bắt được trường hợp C# xác nhận rồi hủy (dòng trở lại y như cũ).
    Đã kiểm trên bản sao CSDL: `TR_EE_LichSuLayCuon_UPDATE` và `TR_EE_LichSuCat_UPDATE` là `AFTER UPDATE` không giới hạn cột, nên đổi `FlgXuatKho` cũng làm tăng số.
  - HMAC snapshot gồm các trường hiện có + `planned_length_m` + `revision`. Android gửi lại `revision` khi xác nhận.
  - `confirm`, trong giao dịch: kiểm HMAC với `revision` gửi lên; `revision` phải bằng giá trị hiện tại, khác → `EXPORT_STALE`
    "Dữ liệu đã thay đổi. Vui lòng quét lại."; nếu `length_mismatch` mà thiếu `length_diff_acknowledged=true` →
    `EXPORT_LENGTH_CONFIRM_REQUIRED` (409), không ghi.
  - `recoveryStatus` (khi mất phản hồi) kiểm HMAC với `revision` gửi lên nhưng **không** đòi bằng giá trị hiện tại,
    vì chính lần xác nhận trước đã làm số này tăng. Cách trả trạng thái giữ như hiện nay.
  - Đánh đổi: thao tác khác trên cùng nguồn cũng làm tăng số (một `TTCuonDay` thường có nhiều cuộn, ví dụ 49; một lần lấy,
    chuyển lẻ hay xác nhận xuất cuộn khác cùng nguồn làm tăng `SOURCE:`; một lần cắt khác cùng cuộn lẻ làm tăng `REEL:`).
    Kiện đã quét nhưng chưa xác nhận khi đó báo "đã thay đổi", người dùng quét lại; không bao giờ ghi sai. CSDL không có
    phiên bản theo từng dòng lịch sử, thêm thì phải đổi cấu trúc, nên tôi chọn chấp nhận đánh đổi này.
- **AD05**: `summary` thêm mẫu số theo từng sản phẩm của kế hoạch: lấy nguyên (kế hoạch = tổng `SoLuongCuonCanLay`,
  đã thực hiện, đã xuất) và đoạn cắt (kế hoạch = số `KeHoachCatChiTiet`, đã thực hiện, đã xuất); thêm `planned_count`.
  Giữ `executed_count`, `exported_count`, `pending_count` như cũ để Android cũ không vỡ. `summaries` vẫn chỉ liệt kê kế hoạch còn kiện chờ xuất.
- **Ghi chú NULL** (bản bàn giao mục 6): `markExported` luôn ghi `GhiChuXuatKho = NULL`, bỏ tham số ghi chú và `normalizeNote`;
  request còn gửi `note` khác rỗng → 422 `EXPORT_NOTE_NOT_ALLOWED` để không lặng lẽ bỏ dữ liệu người dùng nhập.
  Câu UPDATE giữ điều kiện `id` và `FlgXuatKho=0`, kiểm tra đúng 1 dòng.

### 7.2. Android

- Bỏ ô "Ghi chú xuất" (`B4State.note`, `AppModel.updateB4Note`, `MainActivity` dòng ~213–216, trường `note` trong body xác nhận). Đã được anh quyết.
- **Phát hành cùng lúc với backend đợt 3** (B4 Android đang ở mức TEST ONLY theo bản bàn giao, chưa có máy nào dùng thật),
  nên backend không cần nhận request thiếu `revision`. Trong lúc chờ anh duyệt hộp Yes/No, kiện có chiều dài khác kế hoạch
  sẽ bị từ chối với thông báo `EXPORT_LENGTH_CONFIRM_REQUIRED` trên Android (không ghi gì).
- Gửi lại `revision`; tải lại tóm tắt sau mỗi lần xác nhận (thành công hay lỗi) và khi quay lại màn chọn kế hoạch (AD05).
- **Cần anh duyệt giao diện trước khi làm** (đã duyệt 22/12, xem 7.3): hộp Yes/No khi chiều dài thực tế khác kế hoạch, và cách hiển thị mẫu số tiến độ.
  Tôi sẽ mô phỏng hai màn này như vòng kiểm kê. Backend làm trước, Android phần này làm sau khi anh duyệt.
- Cảnh báo pool mâu thuẫn/âm ở B2 Android cũng cần mô phỏng; trong lúc chờ, Android chỉ thấy khả dụng 0 như dữ liệu trả về.

### 7.3. Giao diện Android đã duyệt (bổ sung 22/12)

Anh duyệt bản mô phỏng ngày 22/12 ("đồng ý", kèm "bổ sung thêm nút cho phép xuất khi lệch kế hoạch"):
https://claude.ai/artifact/WMzH9pmHaYChA2WWXjcNge. Chỉ sửa Android; backend đợt 1–3 đã trả đủ dữ liệu. Giữ nguyên kiểu màn hiện có, chỉ thêm phần dưới đây.

**B4-02, kiện lệch chiều dài** (`ExportItem.lengthMismatch = true`)
- Dòng trạng thái chữ cam `#B45309` "Lệch kế hoạch – Cần xác nhận" thay cho "Hợp lệ – Chờ xuất".
- Nhãn chiều dài đổi thành "Chiều dài xuất (thực tế)" cho mọi kiện. Kiện lệch có thêm ô cam: "Kế hoạch {plannedLengthM} m" và "Chênh lệch {−|+}{|lengthM − plannedLengthM|} m".
- Nút chính đổi thành nút cam "XUẤT THEO CHIỀU DÀI THỰC TẾ". Bấm nút mở hộp Có/Không: tiêu đề "Chiều dài khác kế hoạch",
  nội dung "Kế hoạch X m, thực tế Y m (thiếu|dư Z m). Vẫn xuất kho theo Y m?", nút "Không" (đóng, không gửi) và "Có, xuất kho"
  (gửi `length_diff_acknowledged = true`). Kiện không lệch giữ nút xanh "XÁC NHẬN XUẤT KHO", gửi `false` như hiện nay.
- App không bao giờ gửi `true` cho kiện không lệch, và không gửi yêu cầu cho kiện lệch khi chưa chọn "Có".

**Kết quả xác nhận B4** dùng thông báo nổi tự tắt như kiểm kê (xanh khoảng 1,5 giây, đỏ khoảng 3 giây, không có nút OK),
nổi trên màn B4-01 sau khi chuyển màn. Thành công: "Đã xác nhận xuất kho" / "{mã kế hoạch} · {chiều dài} m". Máy chủ từ chối dứt khoát:
"Chưa xuất kho" / thông điệp của máy chủ. Các trường hợp chưa rõ kết quả và lỗi tải lại tiến độ giữ cách báo hiện có (dòng thông báo cố định, màn phục hồi).

**B4-01, tiến độ**
- `PlanSummary` thêm `planned` (`planned_count`) và danh sách sản phẩm (`products`: mã, tên, `whole` và `cut`, mỗi loại có `planned`, `executed`, `exported`).
  Danh sách kế hoạch (`/api/b4/plans`) không có hai trường này thì để 0 và rỗng; tóm tắt (`/summary`) bắt buộc có.
- Ba số lớn: "Đã thực hiện {executed}/{planned}", "Đã xuất {exported}/{planned}", "Chờ xuất {pending}" (không mẫu số). Khi `planned = 0` thì bỏ mẫu số.
- Thanh xanh = đã xuất / kế hoạch (khi `planned > 0`). Dòng nhỏ "Kế hoạch {planned} kiện · số sau dấu / là số kiện kế hoạch".
- Mục gập "Theo sản phẩm ({n})", mở sẵn: mỗi sản phẩm một khung, tên, mã, bảng hai cột "Đã làm" và "Đã xuất" cho dòng "Lấy nguyên" và "Cắt lẻ".
  Dòng nào có `planned = 0` và `executed = 0` thì không hiện. Tiến độ cũ thì mọi số hiện "—" như hiện nay. Ô tìm kế hoạch giữ nguyên.

**B2, thẻ vật tư, quy cách có `has_conflict = true`**
- Ngay dưới tiêu đề "Cuộn chẵn · {length} m": ô cam, dòng đậm "Không công bố số tồn quy cách này", từng câu trong `warnings`
  (nguyên văn máy chủ, mỗi câu một dòng), rồi câu "Khả dụng tạm tính 0. Báo kho kiểm tra lại trước khi lập kế hoạch quy cách này.".
- Trong "Chi tiết nhu cầu và tồn kho", dòng "Tồn thực tế" hiện chữ cam "Không công bố" thay cho số. "Tối đa" và "Tồn khả dụng" vẫn lấy theo `available` (bằng 0).
- Quy cách không mâu thuẫn hiển thị như cũ. Cảnh báo khác (nhóm âm, nguồn thường âm) không thuộc mô phỏng đã duyệt nên chưa hiện.
- Cố lưu vẫn bị máy chủ từ chối như đợt 1, thông báo đỏ cố định ở đầu màn như cách báo lỗi hiện có.

### 7.4. Đợt 4 — kiện thiếu sau kiểm kê trong tiến độ B4 (bổ sung 22/12)

Anh chọn lựa chọn A ngày 22/12 ("đồng ý", sau ví dụ bằng số). Mô phỏng: bản 2 của màn tiến độ trong
https://claude.ai/artifact/WMzH9pmHaYChA2WWXjcNge. Mục tiêu: tiến độ B4 trên Android khớp C# (`LapKeHoachCatDay_DB.GanTienDoXuat`,
`LaySoKienThieuLayNguyen`), chỉ đọc kết quả kiểm kê, không ghi gì và không đổi cấu trúc CSDL.

**Định nghĩa (chép từ C#).** Kiện thiếu = kiện đã thực hiện hợp lệ, chưa xuất (`FlgXuatKho = 0`), có kết quả kiểm kê hiệu lực bằng 0.
Kết quả hiệu lực lấy theo `TonKhoCoDau.cs` dòng 238–266 (`DieuKienHieuLucSql`, `LaThieuHieuLucSql`, `GiaTriHieuLucLayCuonSql`, `GiaTriHieuLucCatSql`):
dòng `KiemKeKhoChiTiet` mới nhất theo `KiemKeKho.ThoiGianDuyet DESC, kk.id DESC, h.id DESC`, đợt `DA_DUYET`/`DA_DUYET_CO_LOI`,
dòng `DA_AP_DUNG`/`LOI_TON_0`. Giá trị = 0 nếu `LOI_TON_0` hoặc `MAC_DINH_0`; ngược lại `ChieuDaiThucTe` (đoạn cắt, `CHO_XUAT_LE`, `LichSuCat_ID`)
hoặc `SoLuongThucTe × COALESCE(ChieuDai_1cuon,0)` (lấy nguyên, `CHO_XUAT_CHAN`, `LichSuLayCuon_ID`). NULL = không có kết quả, kiện không thiếu.
Đợt đang kiểm, đợt hủy, dòng `CHO_DUYET` không có tác dụng. Đợt duyệt sau kiểm lại được thì hết thiếu. Đã xuất thì không còn là kiện thiếu.

**Backend**
- `TonKhoCoDau.php` thêm các hằng SQL trên, chép **nguyên văn** chuỗi C# sau khi ghép (giữ xuống dòng và khoảng trắng), và
  `laThieuSauKiemKe(\PDO $db, string $loai, int $lichSuId): bool` (`$loai` là `chan` hoặc `le` như `ExportRepository`): chạy biểu thức
  giá trị với `ls` là dòng lịch sử đó (`LEFT JOIN TTCuonDay cd` cho lấy nguyên), trả `true` khi giá trị khác NULL và bằng 0.
- `ExportRepository::summary`: với mỗi kiện chưa xuất, gọi hàm trên. Thêm `missing_count` và `missing` trong `whole`/`cut` của từng sản phẩm.
  `pending_count = executed_count − exported_count − missing_count`. Các trường cũ giữ nguyên nghĩa và tên.
- `summaries` (danh sách kế hoạch) giữ kế hoạch khi `pending_count + missing_count > 0`, để kiện thiếu tìm lại được vẫn quét và xác nhận xuất như cũ
  (C# cũng không chặn). Nếu lọc theo `pending_count` thì kế hoạch chỉ còn kiện thiếu sẽ biến khỏi danh sách (đề xuất của tôi).
- Quét, `resolve`, `confirm`, phục hồi: không đổi.
- Bảng `KiemKeKho`/`KiemKeKhoChiTiet` phải có (CSDL đã áp `Migration_KiemKe_20261217.sql`, đúng quy định chung). Không thêm kiểm tra bảng tồn tại.

**Android** (chỉ sửa file đã có)
- `PlanSummary` thêm `missing` (mặc định 0); bất biến đổi thành `executed = exported + pending + missing`. `TienDoLoai` thêm `missing` (mặc định 0).
- Tóm tắt (`/summary`) bắt buộc có `missing_count`; danh sách kế hoạch và `missing` trong sản phẩm thiếu thì coi là 0.
- Màn B4-01 theo mô phỏng bản 2, chỉ khi `missing > 0`: ô cam ngay dưới dòng "Kế hoạch … kiện", chữ đậm "Thiếu sau kiểm kê: {missing} kiện."
  rồi "Đã thực hiện, chưa xuất, kiểm kê đã duyệt ghi 0. Không tính vào Chờ xuất."; bảng từng sản phẩm thêm cột "Thiếu" (chữ cam).
  "Chờ xuất" hiện `pending` máy chủ trả (đã trừ kiện thiếu). `missing = 0` thì màn y như hiện nay. Mẫu số và thanh tiến độ không đổi.

**Kiểm thử**
- Đơn vị: hằng SQL PHP bằng đúng chuỗi C# dán nguyên văn; bảng tình huống: LOI_TON_0 → thiếu; MAC_DINH_0 → thiếu; đếm 140 m → không;
  lấy nguyên đếm 0 cuộn → thiếu, 1 cuộn → không; đợt chưa duyệt hay dòng CHO_DUYET → không; đợt duyệt mới hơn kiểm lại được → không;
  hai đợt cùng `ThoiGianDuyet` → đợt id lớn hơn thắng; không có dòng kiểm kê → không.
- Tính năng (`ExportPlanTest`): ví dụ đã gửi anh: 1 đoạn thiếu → `pending` giảm 1, `missing_count` 1, cột cắt lẻ thiếu 1; xuất kiện đó → thiếu 0, đã xuất +1;
  mọi kiện còn lại đều thiếu → kế hoạch vẫn có trong danh sách với `pending_count` 0.
- Android: test JVM cho bất biến mới và giá trị mặc định.
- Đối chiếu trên bản sao `real-b4-test - Copy.db` đã áp hai migration kiểm kê: thêm vài dòng kiểm kê giả lên kiện chờ xuất thật,
  so `laThieuSauKiemKe` với kết quả chạy chính `KetQuaKiemKeHieuLucSql` của C# trên cùng file.

## 8. Kiểm thử

Test viết trước (TDD), chạy PHPUnit trên SQLite `:memory:` theo `phpunit.xml` và các helper schema có sẵn trong `tests/Support`.

**Lớp chung (`tests/Unit/TonKho/TonKhoCoDauTest.php`)**
1. Bảng khóa Lot, so cả hàm PHP và `KHOA_LOT_SQL` trên cùng danh sách: `A-123/x`→`123`; `" A-B-77/9 "`→`77`; `A-/x`→`A-/x`;
   `/x`→`/x`; `ABC`→`ABC`; `X-1/Y-123/Z`→`1`; `"\tX-5/1\r\n"`→`5`; null→`""`; khoảng trắng không ngắt (U+00A0) không bị bỏ.
2. Nhập 49, lấy 4 → 45.
3. Nhập 49, lấy 10, 6 reel liên kết, 5 reel có lịch sử cắt từ cuộn chẵn → nhóm mâu thuẫn, `ton()` null, pool mâu thuẫn, khả dụng 0, thiếu = đặt trước.
4. Hai Lot cùng sản phẩm, cùng 500 m → pool cộng hai nhóm; pool theo sản phẩm cộng mọi quy cách.
5. Đặt trước 80, thực tế 70 → khả dụng 0, thiếu 10. Pool 0, đặt trước 15 → thiếu 15. Pool −5, đặt trước 0 → khả dụng 0, thiếu 0, có nhóm âm.
6. Phiếu KIEM_KE −3 không tạo cảnh báo nguồn thường âm; nguồn thường −2 thì có.
7. Một reel có hai dòng lịch sử cắt từ cuộn chẵn chỉ tính một lần chuyển lẻ.
8. Nguồn có SoDau/SoCuoi, NhapKho=0 hoặc Temp=1 bị loại.
9. Tổng `docNguonTonChan` gom lại = kết quả câu `NhomTonChanSql` gốc.

**Tính năng**: B2 trả số có dấu và từ chối lưu khi thiếu/mâu thuẫn; B3 từ chối nhóm âm/mâu thuẫn, chọn đúng nguồn FIFO dương,
tìm theo Lot; B4 chiều dài khác kế hoạch phải xác nhận, `revision` đổi (giả lập C# xác nhận rồi hủy bằng UPDATE trực tiếp) → `EXPORT_STALE`,
`note` bị từ chối, ghi chú luôn NULL, mẫu số đúng, khôi phục sau lần xác nhận của chính mình vẫn nhận ra kiện.
Các test hiện có bị ảnh hưởng (ví dụ test ghi chú B4, test `strict`) được sửa theo hành vi mới, không xóa test còn đúng.

**Đối chiếu dữ liệu thật đã sao chép**: chạy lớp chung trên bản sao của `real-b4-test - Copy.db` (đã áp hai migration kiểm kê),
so với kết quả chạy chính SQL của C# trên cùng file; ghi số nhóm mâu thuẫn, nhóm âm, nguồn thường âm để anh xem.

**Nơi chạy**: máy của anh qua phiên điều khiển từ xa, chỉ với `:memory:` và bản sao tạm; biến `DB_DATABASE` đặt rõ cho mỗi lệnh,
không dùng giá trị trong `.env`.

## 9. Việc để lại cho người viết plan

- Thứ tự commit trong từng đợt, tên test cụ thể, cách dựng dữ liệu mẫu từ helper có sẵn.
- Cách tách `NGUON_TON_CHAN_SQL` khỏi `NhomTonChanSql` sao cho vẫn chép nguyên văn phần nối và điều kiện.
- Commit: chỉ `git add -- <đường dẫn>`; commit từ máy ảo cần anh cho phép xóa file khóa của git, nếu không thì commit qua phiên điều khiển từ xa. Không push.
