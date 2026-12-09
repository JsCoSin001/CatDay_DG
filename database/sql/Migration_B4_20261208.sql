-- TEST ONLY. Preflight 0/8 columns; stop on partial. Apply with fail-on-error.
BEGIN IMMEDIATE;
ALTER TABLE LichSuCat ADD COLUMN FlgXuatKho INTEGER NOT NULL DEFAULT 0 CHECK (typeof(FlgXuatKho)='integer' AND FlgXuatKho IN (0,1));
ALTER TABLE LichSuCat ADD COLUMN NguoiXacNhanXuat TEXT NULL;
ALTER TABLE LichSuCat ADD COLUMN ThoiGianXuatKho TEXT NULL;
ALTER TABLE LichSuCat ADD COLUMN GhiChuXuatKho TEXT NULL CHECK (
    (FlgXuatKho=0 AND NguoiXacNhanXuat IS NULL AND ThoiGianXuatKho IS NULL AND GhiChuXuatKho IS NULL)
    OR (FlgXuatKho=1 AND NguoiXacNhanXuat IS NOT NULL AND length(trim(NguoiXacNhanXuat))>0
        AND ThoiGianXuatKho IS NOT NULL AND length(trim(ThoiGianXuatKho))>0
        AND (GhiChuXuatKho IS NULL OR (typeof(GhiChuXuatKho)='text' AND length(GhiChuXuatKho) BETWEEN 1 AND 500)))
);
ALTER TABLE LichSuLayCuon ADD COLUMN FlgXuatKho INTEGER NOT NULL DEFAULT 0 CHECK (typeof(FlgXuatKho)='integer' AND FlgXuatKho IN (0,1));
ALTER TABLE LichSuLayCuon ADD COLUMN NguoiXacNhanXuat TEXT NULL;
ALTER TABLE LichSuLayCuon ADD COLUMN ThoiGianXuatKho TEXT NULL;
ALTER TABLE LichSuLayCuon ADD COLUMN GhiChuXuatKho TEXT NULL CHECK (
    (FlgXuatKho=0 AND NguoiXacNhanXuat IS NULL AND ThoiGianXuatKho IS NULL AND GhiChuXuatKho IS NULL)
    OR (FlgXuatKho=1 AND NguoiXacNhanXuat IS NOT NULL AND length(trim(NguoiXacNhanXuat))>0
        AND ThoiGianXuatKho IS NOT NULL AND length(trim(ThoiGianXuatKho))>0
        AND (GhiChuXuatKho IS NULL OR (typeof(GhiChuXuatKho)='text' AND length(GhiChuXuatKho) BETWEEN 1 AND 500)))
);
COMMIT;
