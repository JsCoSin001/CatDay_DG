# B3–B4 Candidate 001 — Báo cáo tự kiểm 08/12/2026

## Bằng chứng đã chạy
- Schema: `python tests/Standalone/b4_schema_check.py <offline-db>` — 23 PASS, exit 0, schema/index/FK/trigger/rows/sequence giữ nguyên ngoài 8 cột mới, reject flag/meta sai, SHA nguồn không đổi. Tool copy schema bổ sung chạy 0→8 và 8→8 no-op trên DB mới đều exit 0. Full schema DDL 150 objects nạp vào DB trống integrity_check ok.
- `php tests/Standalone/b4_export_test.php <offline-db>` — 54 PASS, exit 0: code production B4 chạy trên bản sao SQLite bằng bridge PDO sẵn có, không phải Laravel HTTP. Bao gồm QR canonical/overflow, quyền, B3 QR guard, label, ID cùng số khác loại, HET, scan read-only, stale, note, actor, confirm, replay, recovery, rollback, 4 cột nghiệp vụ, SQL oracle 500→300.
- `python tests/Standalone/b4_concurrency_test.py <offline-db>` — exit 0: hai tiến trình PHP riêng, connection riêng, cùng test DB và snapshot; đúng 1 winner, loser EXPORT_ALREADY_DONE, metadata winner và bảng khác giữ đúng. Không phải concurrent HTTP/POS.
- Kotlin CLI 1.9.0 + Java: compile `B4State.kt`, `LabelData.kt`, `tests/Standalone/b4_kotlin_check.kt` thành jar độc lập, chạy 21 PASS. Không thay cho Android Gradle/Compose/JUnit test.
- PHP Simple Plan DB standalone 44 PASS (bao gồm 14 core), exit 0; JavaScript 105 PASS, 0 FAIL, 43 SKIP (148); PHP lint 102 file, exit 0.
- `php artisan route:list --path=api/b4` exit 255, thiếu vendor/autoload.php. Thiếu Composer/PDO SQLite/extension cần thiết, SDK35/JDK17/thiết bị POS. Không chạy PHPUnit, full Android build, JUnit Android, HTTPS/auth/CSRF runtime, fault injection qua network hay UI thiết bị. Không có APK được nghiệm thu.

## Rulings / sai khác kỹ thuật so với plan
- Người dùng cho tiếp tục sau T01 partial; không có subagent tool nên thực hiện inline trên bản giải nén cách ly, tự rà soát. Không tuyên bố quy trình review độc lập A hay RED/GREEN đầy đủ; các test thực thi được và log kèm; T12 giao QA ngoài. Chi phí nếu sai: cần thêm vòng QA/fix trước nghiệm thu.
- Bổ sung EnsureActiveUser.php (chỉ nhánh lỗi B4), ExportRejected.php để phân loại từ chối trước ghi; test helpers/standalone để kiểm tra khi thiếu Laravel runtime. Không đổi thuật toán Simple Plan hoặc B3Transaction. Rủi ro hợp đồng middleware HTTP còn phải kiểm thực.
- Khi đọc dữ liệu tem sau cắt lỗi, trả label_data null và cảnh báo, không giả in hoặc lặp ghi; nghiệp vụ cắt giữ nguyên. Cần test runtime payload/recovery trong B3.
- Journal fail-closed và POST B4 one-shot, bảo toàn pending nếu không rõ kết quả; khóa cả frame đầu đọc trong lúc xem kiện/ghi chú; keyboard wedge và bàn phím vật lý có thể không phân biệt được, UI vẫn cần soft IME, QA bắt buộc trên POS. Không đổi native camera class/dependencies.
- Danh sách kế hoạch loại khỏi danh sách quét các plan có lịch sử không hợp lệ, báo số plan cần B2 đối chiếu. Giữ ràng buộc tối đa 100 theo plan. Không thêm nghiệp vụ hoàn thành kế hoạch.
- Tool schema copy chỉ tạo file mới, không bao giờ sửa nguồn; snapshot DDL chỉ để tham chiếu. Không đổi schema ngoài 8 cột. Không có trigger chống sửa lịch sử sau xuất tại B2 vì hoãn; production NO-GO.
- Snapshot dùng app key staging; nếu đổi key khi pending, recovery có thể MISMATCH và giữ khóa. Không tự hủy pending, không tự replay; B2 giải tỏa tương lai.

## Trạng thái task
T01 PARTIAL (baseline + môi trường thiếu); T02 code + schema check PASS; T03–T07 code + standalone kiểm chứng một phần, HTTP/PHPUnit chưa chạy; T08–T09 code + Kotlin thuần, APK/UI/POS chưa chạy; T10 PARTIAL; T11 đóng gói mã nguồn không APK; T12 NOT_RUN (QA ngoài). Không có kết luận production-ready.

Chi tiết command, exit, logs trong gói evidence kèm handoff. Mọi sửa tiếp phải có diff/manifest/hash mới. B2/B5 giữ nguyên TODO được duyệt.
