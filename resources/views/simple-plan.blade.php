<!doctype html>
<html lang="vi">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="csrf-token" content="{{ csrf_token() }}">
    <meta name="simple-plan-api" content="{{ url('/api/b3/simple-plan') }}">
    <title>Lập kế hoạch cắt dây</title>
    <link rel="stylesheet" href="{{ asset('css/cat-day/simple-plan.css') }}?v={{ filemtime(public_path('css/cat-day/simple-plan.css')) }}">
    <script defer src="{{ asset('js/cat-day/simple-plan-rules.js') }}?v={{ filemtime(public_path('js/cat-day/simple-plan-rules.js')) }}"></script>
    <script defer src="{{ asset('js/cat-day/simple-plan.js') }}?v={{ filemtime(public_path('js/cat-day/simple-plan.js')) }}"></script>
</head>
<body>
<header class="sp-header"><strong>CÔNG ĐOẠN CẮT/LẤY DÂY</strong><a href="{{ route('b3.page') }}" id="sp-back">← Quay lại B3</a></header>
<main class="sp-main">
    <h1>Lập kế hoạch cắt dây</h1>
    <p id="sp-message" class="sp-message" role="alert" hidden></p>
    <div id="sp-busy" role="status" hidden>Đang xử lý dữ liệu…</div>
    <section class="sp-card">
        <h2>1. Nhập file đơn hàng</h2>
        <form id="sp-import-form" class="sp-row">
            <label class="sp-flex">File Excel (.xlsx)<input id="sp-file" type="file" accept=".xlsx" required></label>
            <button class="sp-primary" type="submit">Đọc file Excel</button>
        </form>
        <p class="sp-help">Một file gồm một đơn hàng và một đối tượng công nợ; tiêu đề tại dòng 6 theo mẫu ERP.</p>
        <div id="sp-orders" hidden></div>
    </section>
    <section class="sp-card" id="sp-plan" hidden>
        <h2>2. Thông tin kế hoạch</h2>
        <div class="sp-fields">
            <label>Mã đơn hàng gốc<input id="sp-order" readonly></label>
            <label>Hậu tố (số tăng dần)<input id="sp-suffix" inputmode="numeric" pattern="[0-9]+" maxlength="10" autocomplete="off"></label>
            <label>Người nhận từ Excel<input id="sp-recipient" readonly></label>
            <label>Người cắt *<select id="sp-worker"><option value="">— Chọn người cắt —</option></select></label>
            <label class="sp-span">Ghi chú<input id="sp-note" maxlength="1000" autocomplete="off"></label>
        </div>
        <p class="sp-help">Mã kế hoạch sẽ lưu: <strong id="sp-plan-code"></strong>. Hậu tố tối thiểu: <strong id="sp-minimum"></strong>. <button class="sp-small" type="button" data-sp-action="use-minimum">Dùng số đề xuất</button></p>
        <h2>3. Danh sách vật tư</h2>
        <p class="sp-help">Nhấn từng dòng để chọn tồn kho. Số lượng Excel chỉ tham khảo; không giới hạn số mét lập kế hoạch. Cột “Đã lập” chỉ tính những lần lưu thành công trong phiên này.</p>
        <div class="sp-table-wrap"><table class="sp-table">
            <thead><tr><th>Dòng Excel</th><th>Mã / Tên vật tư</th><th>Nhu cầu (m)</th><th>Đã lập (m)</th><th>Còn lại (m)</th><th>Đang nhập (m)</th><th>Trạng thái / Người cắt</th><th>Thao tác</th></tr></thead>
            <tbody id="sp-materials"></tbody>
        </table></div>
        <div class="sp-footer"><strong>Tổng chiều dài kế hoạch đang nhập: <span id="sp-total">0</span> m</strong><button class="sp-primary" id="sp-save" type="button">Lưu kế hoạch</button></div>
    </section>
</main>
<dialog id="sp-warning" class="sp-dialog">
    <h2>Đơn hàng đã có kế hoạch</h2><p id="sp-warning-text"></p>
    <div id="sp-existing-detail" hidden></div>
    <div class="sp-actions">
        <button type="button" data-sp-action="details">Xem chi tiết</button>
        <button type="button" class="sp-primary" data-sp-action="continue-warning">Tiếp tục lập kế hoạch</button>
        <button type="button" data-sp-action="cancel-warning">Hủy</button>
    </div>
</dialog>
<dialog id="sp-inventory" class="sp-dialog sp-inventory">
    <div class="sp-row"><h2 id="sp-inventory-title" class="sp-flex">Khai báo lấy/cắt dây</h2><button type="button" data-sp-action="close-inventory" aria-label="Đóng">×</button></div>
    <p id="sp-inventory-summary" class="sp-help"></p>
    <div class="sp-tabs" role="tablist" aria-label="Loại cuộn dây">
        <button id="sp-tab-full" type="button" role="tab" aria-selected="true" aria-controls="sp-panel-full" data-sp-action="tab-full">Cuộn chẵn</button>
        <button id="sp-tab-partial" type="button" role="tab" aria-selected="false" aria-controls="sp-panel-partial" data-sp-action="tab-partial">Cuộn lẻ</button>
    </div>
    <section id="sp-panel-full" role="tabpanel" aria-labelledby="sp-tab-full"><p class="sp-help">Đơn vị tồn: cuộn. Mỗi nhóm cắt dùng một cuộn nguồn; tổng nhóm nhỏ hơn quy cách.</p><div class="sp-table-wrap"><table class="sp-table"><thead><tr><th>1C đơn vị (m)</th><th>Tồn thực tế</th><th>Đặt trước</th><th>Nháp dòng khác</th><th>Tồn còn lại</th><th>SL cuộn lấy</th><th>Cắt lẻ từ cuộn chẵn</th></tr></thead><tbody id="sp-full-rows"></tbody></table></div></section>
    <section id="sp-panel-partial" role="tabpanel" aria-labelledby="sp-tab-partial" hidden><p class="sp-help">Đơn vị tồn: mét. Nhập từng đoạn, cách nhau bằng dấu ;.</p><div class="sp-table-wrap"><table class="sp-table"><thead><tr><th>Lot cuộn lẻ</th><th>Tồn thực tế</th><th>Đặt trước</th><th>Nháp dòng khác</th><th>Tồn còn lại</th><th>Số đầu</th><th>Số cuối</th><th>CD cắt (m)</th></tr></thead><tbody id="sp-partial-rows"></tbody></table></div></section>
    <p id="sp-inventory-error" class="sp-error" role="alert" hidden></p>
    <div class="sp-summary"><span>Cuộn chẵn: <strong id="sp-full-total">0</strong> m</span><span>Cuộn lẻ: <strong id="sp-partial-total">0</strong> m</span><span>Tổng: <strong id="sp-edit-total">0</strong> m</span></div>
    <div class="sp-actions"><button type="button" data-sp-action="clear-inventory">Bỏ phương án đang nhập</button><button type="button" data-sp-action="close-inventory">Hủy</button><button class="sp-primary" id="sp-confirm-inventory" type="button" data-sp-action="confirm-inventory">Xác nhận phương án</button></div>
</dialog>
<dialog id="sp-saved" class="sp-dialog">
    <h2>Lưu kế hoạch thành công!</h2><p id="sp-saved-text"></p><p id="sp-saved-error" class="sp-error" role="alert" hidden></p><p>Bạn có muốn tiếp tục lập kế hoạch từ file Excel này không?</p>
    <div class="sp-actions"><button type="button" class="sp-primary" data-sp-action="continue-saved">Có – Tiếp tục lập kế hoạch</button><button type="button" data-sp-action="end-saved">Không – Kết thúc</button></div>
</dialog>
</body>
</html>
