-- Read-only; inspect BEFORE and AFTER. Expected 0 before, 8 after; partial STOP.
SELECT 'LichSuCat' AS history_table,name,type,"notnull",dflt_value FROM pragma_table_info('LichSuCat') WHERE name IN ('FlgXuatKho','NguoiXacNhanXuat','ThoiGianXuatKho','GhiChuXuatKho')
UNION ALL SELECT 'LichSuLayCuon',name,type,"notnull",dflt_value FROM pragma_table_info('LichSuLayCuon') WHERE name IN ('FlgXuatKho','NguoiXacNhanXuat','ThoiGianXuatKho','GhiChuXuatKho');
SELECT name,sql FROM sqlite_master WHERE type='table' AND name IN ('LichSuCat','LichSuLayCuon');
PRAGMA integrity_check;
PRAGMA foreign_key_check;
