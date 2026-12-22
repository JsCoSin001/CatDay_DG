<?php
namespace App\Repositories\KiemKe;

use App\Support\B3\B3Exception;
use Illuminate\Support\Facades\DB;

/** Toàn bộ SQL đọc/ghi kiểm kê của Android. Chỉ ghi bảng KiemKeKhoChiTiet (spec mục 7.5). */
final class KiemKeRepository
{
    private function pdo(): \PDO { return DB::connection()->getPdo(); }

    public function rows(string $sql, array $p = []): array
    {
        $q = $this->pdo()->prepare($sql);
        $q->execute($p);
        return $q->fetchAll(\PDO::FETCH_ASSOC);
    }

    private function exec(string $sql, array $p): int
    {
        $q = $this->pdo()->prepare($sql);
        $q->execute($p);
        return $q->rowCount();
    }

    /** Username nếu người dùng đang hoạt động và có vai trò kiểm kê (KK-01: Admin, Wh, Worker_WH). */
    public function nguoiKiemKe(int $userId): ?string
    {
        $r = $this->rows("SELECT u.username FROM users u JOIN user_roles ur ON ur.user_id=u.user_id JOIN roles r ON r.role_id=ur.role_id
            WHERE u.user_id=? AND u.is_active=1 AND r.role_name IN ('Admin','Wh','Worker_WH') LIMIT 1", [$userId])[0] ?? null;
        return is_string($r['username'] ?? null) && trim($r['username']) !== '' ? $r['username'] : null;
    }

    /** Cờ KiemKeKho bật: GiaTri.Trim() so 'true' không phân biệt hoa thường, như C#. */
    public function coBat(): bool
    {
        $v = $this->rows("SELECT GiaTri FROM ConfigApp WHERE Ten='KiemKeKho'")[0]['GiaTri'] ?? null;
        return is_string($v) && strcasecmp(trim($v), 'true') === 0;
    }

    /** Đợt Android được ghi: chỉ DANG_KIEM_KE (UX_KK_Active bảo đảm tối đa một đợt chưa duyệt). */
    public function dotDangKiem(): ?array
    {
        return $this->rows("SELECT id, MaDot, ThoiGianBatDau FROM KiemKeKho WHERE TrangThai='DANG_KIEM_KE' ORDER BY id LIMIT 2")[0] ?? null;
    }

    public function bayGio(): string
    {
        return (string) $this->rows("SELECT strftime('%Y-%m-%dT%H:%M:%fZ','now') g")[0]['g'];
    }

    // ── Dòng kiểm kê ──

    public function dongTheoId(int $dotId, int $id): ?array
    {
        return $this->rows('SELECT * FROM KiemKeKhoChiTiet WHERE KiemKeKho_ID=? AND id=?', [$dotId, $id])[0] ?? null;
    }

    public function dongTheoKhoa(int $dotId, string $khoa): ?array
    {
        return $this->rows('SELECT * FROM KiemKeKhoChiTiet WHERE KiemKeKho_ID=? AND KhoaDoiTuong=? COLLATE BINARY', [$dotId, $khoa])[0] ?? null;
    }

    /** Dòng của đợt có QR này trong QrDaQuetJson (KK-04). JSON hỏng làm câu lệnh lỗi: báo dữ liệu dòng hỏng. */
    public function dongTheoQr(int $dotId, string $qr): ?array
    {
        try {
            $r = $this->rows("SELECT ct.id FROM KiemKeKhoChiTiet ct, json_each(ct.QrDaQuetJson) j
                WHERE ct.KiemKeKho_ID=? AND json_extract(j.value,'$.Qr')=? COLLATE BINARY ORDER BY ct.id LIMIT 1", [$dotId, $qr])[0] ?? null;
        } catch (\PDOException) {
            throw B3Exception::make('KIEM_KE_DU_LIEU_HONG', 'Dữ liệu một dòng kiểm kê của đợt không đúng định dạng. Cần kiểm tra trên máy tính.', 409);
        }
        return $r ? $this->dongTheoId($dotId, (int) $r['id']) : null;
    }

    public function dongCuaDot(int $dotId): array
    {
        return $this->rows('SELECT * FROM KiemKeKhoChiTiet WHERE KiemKeKho_ID=? ORDER BY id', [$dotId]);
    }

    public function themDong(array $cot): int
    {
        $ten = array_keys($cot);
        $n = $this->exec('INSERT INTO KiemKeKhoChiTiet(' . implode(',', $ten) . ') VALUES(' . implode(',', array_fill(0, count($ten), '?')) . ')', array_values($cot));
        if ($n !== 1) throw new \RuntimeException('KiemKeKhoChiTiet insert');
        return (int) $this->pdo()->lastInsertId();
    }

    public function suaDong(int $id, array $cot): void
    {
        $set = implode(',', array_map(fn($c) => $c . '=?', array_keys($cot)));
        if ($this->exec("UPDATE KiemKeKhoChiTiet SET $set WHERE id=?", [...array_values($cot), $id]) !== 1) throw new \RuntimeException('KiemKeKhoChiTiet update');
    }

    public function xoaDong(int $id): void
    {
        if ($this->exec('DELETE FROM KiemKeKhoChiTiet WHERE id=?', [$id]) !== 1) throw new \RuntimeException('KiemKeKhoChiTiet delete');
    }
}
