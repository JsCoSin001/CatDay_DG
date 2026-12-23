-- Thông báo kế hoạch cho người cắt: bảng "đã nhận" và giờ thông báo. Chạy lại nhiều lần không sao.
-- Sao lưu trước khi chạy; dừng ngay khi có lỗi.
BEGIN IMMEDIATE;
CREATE TABLE IF NOT EXISTS KeHoachDaNhan (
  KeHoach_ID   INTEGER NOT NULL REFERENCES KeHoach(id)    ON DELETE CASCADE,
  Users_id     INTEGER NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
  ThoiGianNhan TEXT    NOT NULL, -- giờ UTC, yyyy-MM-ddTHH:mm:ssZ
  PRIMARY KEY (KeHoach_ID, Users_id)
);
-- Chuyển kế hoạch sang người khác rồi chuyển lại thì báo như kế hoạch mới.
CREATE TRIGGER IF NOT EXISTS TR_KeHoachDaNhan_DoiNguoi AFTER UPDATE OF Users_id ON KeHoach
WHEN NEW.Users_id IS NOT OLD.Users_id
BEGIN DELETE FROM KeHoachDaNhan WHERE KeHoach_ID = NEW.id; END;
-- Giờ thông báo (giờ Việt Nam). Đã có dòng này thì giữ nguyên giá trị; xóa dòng này là không giới hạn giờ.
INSERT INTO ConfigApp(Ten, GiaTri)
SELECT 'Notice_time', '4:00-22:00' WHERE NOT EXISTS (SELECT 1 FROM ConfigApp WHERE Ten = 'Notice_time');
COMMIT;
