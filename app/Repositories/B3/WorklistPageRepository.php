<?php

namespace App\Repositories\B3;

use Collator;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;

class WorklistPageRepository
{
    private const PAGE_SIZE = 10;

    /** $planIds: chỉ lấy các kế hoạch này; null là mọi kế hoạch của người dùng. */
    public function page(int $userId, ?array $planIds, string $section, int $page): array
    {
        $completed = $section === 'completed';
        if (!$completed) {
            $this->registerCollations();
        }
        $size = self::PAGE_SIZE;
        $order = $completed
            ? 'performed_at DESC, row_kind, row_id'
            : 'progress_rank, ten_san_pham COLLATE b3_product, ma_ke_hoach COLLATE b3_plan, row_kind, row_id';
        $details = $completed
            ? 'D.MaQuetThucTe AS lot, D.SoDauTruoc AS before_start, D.SoCuoiTruoc AS before_end,
               D.SoDauCat AS cut_start, D.SoCuoiCat AS cut_end, D.SoDauSau AS after_start, D.SoCuoiSau AS after_end,
               D.FlgXuatKho AS da_xuat'
            : 'D.MaCuon AS lot, D.SoDau AS before_start, D.SoCuoi AS before_end,
               NULL AS cut_start, NULL AS cut_end, NULL AS after_start, NULL AS after_end';
        $join = $completed ? 'LichSuCat AS D ON D.id = R.history_id' : 'TonCuonLe AS D ON D.id = R.partial_id';
        $sql = $this->workRows($completed, $planIds === null ? null : count($planIds)).<<<SQL
            , totals AS (
                SELECT COUNT(*) AS total FROM work_rows
            ), bounds AS (
                SELECT total, MAX(1, (total + $size - 1) / $size) AS last_page FROM totals
            ), pagination AS (
                SELECT total, last_page, MIN(?, last_page) AS page FROM bounds
            ), page_rows AS (
                SELECT * FROM work_rows ORDER BY $order LIMIT $size
                OFFSET (SELECT (page - 1) * $size FROM pagination)
            )
            SELECT R.*, P.total, P.page, P.last_page, $details
            FROM pagination AS P
            LEFT JOIN page_rows AS R ON 1 = 1
            LEFT JOIN $join
            ORDER BY $order
            SQL;
        $records = DB::select($sql, [$userId, ...($planIds ?? []), $page]);
        $meta = $records[0];
        $total = (int) $meta->total;

        return [
            'rows' => $total === 0 ? [] : array_map(fn ($row) => $this->displayRow($row, $completed), $records),
            'page' => (int) $meta->page,
            'last_page' => (int) $meta->last_page,
            'total' => $total,
        ];
    }

    private function workRows(bool $completed, ?int $planCount): string
    {
        $scope = $planCount === null ? '' : 'AND K.id IN ('.implode(',', array_fill(0, $planCount, '?')).')';
        $wholeFilter = $completed ? 'taken >= required' : 'taken < required';
        $wholeTime = $completed ? 'MAX(L.ThoiGianThucHien)' : 'NULL';
        $cutHistoryJoin = $completed ? 'JOIN' : 'LEFT JOIN';
        $cutFilter = $completed ? '' : 'AND H.id IS NULL';
        $cutTime = $completed ? 'H.ThoiGianThucHien' : 'NULL';
        $cutProgress = $completed ? '0' : <<<'SQL'
            CASE WHEN COALESCE(S.taken, 0) > 0 OR EXISTS (
                SELECT 1 FROM KeHoachCatNhom AS OtherGroup
                JOIN KeHoachCatChiTiet AS OtherCut ON OtherCut.KeHoachCatNhom_ID = OtherGroup.id
                JOIN LichSuCat AS OtherHistory ON OtherHistory.KeHoachCatChiTiet_ID = OtherCut.id
                WHERE OtherGroup.KeHoachHang_ID = I.item_id
                  AND OtherGroup.QuyCachCuonChan_ID IS N.QuyCachCuonChan_ID
            ) THEN 0 ELSE 1 END
            SQL;

        return <<<SQL
            WITH items AS (
                SELECT KH.id AS item_id, K.id AS ke_hoach_id, K.MaKeHoach AS ma_ke_hoach, SP.Ten AS ten_san_pham
                FROM KeHoach AS K
                JOIN KeHoachHang AS KH ON KH.KeHoach_ID = K.id
                JOIN DanhSachMaSP AS SP ON SP.id = KH.DanhSachMaSP_ID
                WHERE K.Users_id = ? AND K.TrangThai = 'ACTIVE' $scope
            ), specs AS (
                SELECT Q.id AS spec_id, I.item_id, I.ke_hoach_id, I.ma_ke_hoach, I.ten_san_pham,
                    Q.ChieuDai1Cuon AS reel_length, Q.SoLuongCuonCanLay AS required,
                    COALESCE(SUM(L.SoLuong), 0) AS taken, $wholeTime AS last_taken_at
                FROM items AS I
                JOIN KeHoachHangQuyCachCuonChan AS Q ON Q.KeHoachHang_ID = I.item_id
                LEFT JOIN LichSuLayCuon AS L ON L.QuyCachCuonChan_ID = Q.id
                GROUP BY Q.id
            ), work_rows AS (
                SELECT 0 AS row_kind, spec_id AS row_id, ke_hoach_id, ma_ke_hoach, ten_san_pham,
                    reel_length AS chieu_dai_lay, required AS so_luong_cuon, taken, NULL AS so_cuon_cat_le,
                    NULL AS partial_id, NULL AS history_id,
                    CASE WHEN taken > 0 THEN 0 ELSE 1 END AS progress_rank, last_taken_at AS performed_at
                FROM specs
                WHERE required > 0 AND $wholeFilter
                UNION ALL
                SELECT 1, C.id, I.ke_hoach_id, I.ma_ke_hoach, I.ten_san_pham,
                    C.ChieuDaiCanCat, NULL, NULL, 1, N.TonCuonLe_ID, H.id, $cutProgress, $cutTime
                FROM items AS I
                JOIN KeHoachCatNhom AS N ON N.KeHoachHang_ID = I.item_id
                JOIN KeHoachCatChiTiet AS C ON C.KeHoachCatNhom_ID = N.id
                LEFT JOIN specs AS S ON S.spec_id = N.QuyCachCuonChan_ID AND S.item_id = I.item_id
                $cutHistoryJoin LichSuCat AS H ON H.KeHoachCatChiTiet_ID = C.id
                WHERE (N.QuyCachCuonChan_ID IS NULL OR S.spec_id IS NOT NULL) $cutFilter
            )
            SQL;
    }

    private function displayRow(object $row, bool $completed): array
    {
        $whole = (int) $row->row_kind === 0;
        $status = $completed ? 'Đã thực hiện' : ((int) $row->progress_rank === 0 ? 'Đang thực hiện' : 'Chưa thực hiện');
        if ($whole) {
            $status .= " ($row->taken/$row->so_luong_cuon)";
        }

        return [
            'work_id' => ($whole ? 'whole-' : 'cut-detail-').$row->row_id,
            'ke_hoach_id' => (int) $row->ke_hoach_id,
            'ma_ke_hoach' => $row->ma_ke_hoach,
            'ten_san_pham' => $row->ten_san_pham,
            'lot' => $row->lot,
            'tinh_trang' => $status,
            'completed' => $completed,
            'so_luong_cuon' => $row->so_luong_cuon,
            'so_cuon_cat_le' => $row->so_cuon_cat_le,
            'chieu_dai_lay' => $row->chieu_dai_lay,
            'so_truoc_cat' => $this->pair($row->before_start, $row->before_end),
            'so_da_cat' => $this->pair($row->cut_start, $row->cut_end),
            'so_con_lai' => $this->pair($row->after_start, $row->after_end),
            // Để app in lại tem đoạn đã cắt; lấy nguyên cuộn và việc chưa làm thì để trống.
            'history_id' => $row->history_id === null ? null : (int) $row->history_id,
            'da_xuat' => (int) ($row->da_xuat ?? 0) === 1,
        ];
    }

    private function pair(?int $start, ?int $end): ?array
    {
        return $start === null || $end === null ? null : [$start, $end];
    }

    private function registerCollations(): void
    {
        $pdo = DB::connection()->getReadPdo();
        if (class_exists(Collator::class)) {
            $product = new Collator('vi');
            $product->setStrength(Collator::PRIMARY);
            $plan = new Collator('vi');
            $plan->setStrength(Collator::PRIMARY);
            $plan->setAttribute(Collator::NUMERIC_COLLATION, Collator::ON);
            $pdo->sqliteCreateCollation('b3_product', $product->compare(...));
            $pdo->sqliteCreateCollation('b3_plan', $plan->compare(...));
        } else {
            $fold = $this->vietnameseSortKey(...);
            $pdo->sqliteCreateCollation('b3_product', static fn ($a, $b) => strcmp($fold($a), $fold($b)));
            $pdo->sqliteCreateCollation('b3_plan', static fn ($a, $b) => strnatcmp($fold($a), $fold($b)));
        }
    }

    private function vietnameseSortKey(string $value): string
    {
        // Ignore tones while preserving the distinct letters of the Vietnamese alphabet.
        $tones = [
            '/[àáảãạ]/u' => 'a', '/[ằắẳẵặ]/u' => 'ă', '/[ầấẩẫậ]/u' => 'â',
            '/[èéẻẽẹ]/u' => 'e', '/[ềếểễệ]/u' => 'ê', '/[ìíỉĩị]/u' => 'i',
            '/[òóỏõọ]/u' => 'o', '/[ồốổỗộ]/u' => 'ô', '/[ờớởỡợ]/u' => 'ơ',
            '/[ùúủũụ]/u' => 'u', '/[ừứửữự]/u' => 'ư', '/[ỳýỷỹỵ]/u' => 'y',
        ];
        $value = preg_replace(array_keys($tones), array_values($tones), Str::lower($value));
        $value = preg_replace('/[\x{0300}\x{0301}\x{0303}\x{0309}\x{0323}]/u', '', $value);
        $value = strtr($value, [
            "a\u{0306}" => 'ă', "a\u{0302}" => 'â', "e\u{0302}" => 'ê',
            "o\u{0302}" => 'ô', "o\u{031B}" => 'ơ', "u\u{031B}" => 'ư',
        ]);

        return Str::ascii(strtr($value, [
            'a' => 'aa', 'ă' => 'ab', 'â' => 'ac', 'd' => 'da', 'đ' => 'db',
            'e' => 'ea', 'ê' => 'eb', 'o' => 'oa', 'ô' => 'ob', 'ơ' => 'oc',
            'u' => 'ua', 'ư' => 'ub',
        ]), 'vi');
    }
}
