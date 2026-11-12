<div id="{{ $prefix }}table-scroll" class="table-scroll" tabindex="0" aria-labelledby="{{ $titleId }}">
    <table class="table app-table align-middle mb-0" aria-labelledby="{{ $titleId }}">
        <thead>
            <tr>
                <th scope="col" class="text-end">STT</th>
                <th scope="col">Mã kế hoạch</th>
                <th scope="col">Tên sản phẩm</th>
                <th scope="col">Lot</th>
                <th scope="col">Tình trạng</th>
                <th scope="col" class="text-end">SL cuộn chẵn</th>
                <th scope="col" class="text-end">SL cắt lẻ</th>
                <th scope="col" class="text-end">Chiều dài lấy</th>
                <th scope="col" class="text-end">Số trước cắt</th>
                <th scope="col" class="text-end">Số đã cắt</th>
                <th scope="col" class="text-end">Số còn lại</th>
            </tr>
        </thead>
        <tbody id="{{ $prefix }}plan-table-body"></tbody>
    </table>
    <p id="{{ $prefix }}empty-state" class="empty-state" role="status" hidden></p>
</div>
<nav id="{{ $prefix }}pagination" class="pagination-shell" aria-labelledby="{{ $titleId }}" hidden>
    <div id="{{ $prefix }}desktop-pagination" class="desktop-pagination"></div>
    <div class="mobile-pagination">
        <button id="{{ $prefix }}mobile-prev" type="button" class="page-nav" aria-label="Trang trước" disabled>‹</button>
        <span id="{{ $prefix }}mobile-page-label" aria-live="polite">Trang 1/1</span>
        <button id="{{ $prefix }}mobile-next" type="button" class="page-nav" aria-label="Trang sau" disabled>›</button>
    </div>
</nav>
