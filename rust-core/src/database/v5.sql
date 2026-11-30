-- The Rust migration supplies one normalized occurrence key for each v4 row.
-- Stage both tables before replacing any keys: raw portal IDs can look like
-- a new key, so updating primary keys in place is not safe.
CREATE TEMP TABLE lesson_v5_rows AS
SELECT k.new_id AS idTkb, l.hocKy, l.tuanHocKy, k.normalized_date AS ngayHoc,
       l.thuKieuSo, l.tietBatDau, l.soTiet, l.maMon, l.tenMon, l.soTinChi,
       l.maPhong, l.tenGiangVien, l.tenLop, l.maNhom
FROM lessons AS l LEFT JOIN lesson_v5_keys AS k ON k.old_id = l.idTkb;

CREATE TEMP TABLE lesson_v5_notes AS
SELECT COALESCE(k.new_id, 'legacy:v4:' || n.lessonId) AS lessonId,
       n.note, n.updatedAt
FROM lesson_notes AS n LEFT JOIN lesson_v5_keys AS k ON k.old_id = n.lessonId;

DELETE FROM lessons;
INSERT INTO lessons (idTkb,hocKy,tuanHocKy,ngayHoc,thuKieuSo,tietBatDau,soTiet,maMon,tenMon,soTinChi,maPhong,tenGiangVien,tenLop,maNhom)
SELECT idTkb,hocKy,tuanHocKy,ngayHoc,thuKieuSo,tietBatDau,soTiet,maMon,tenMon,soTinChi,maPhong,tenGiangVien,tenLop,maNhom FROM lesson_v5_rows;
DELETE FROM lesson_notes;
INSERT INTO lesson_notes (lessonId,note,updatedAt)
SELECT lessonId,note,updatedAt FROM lesson_v5_notes;

DROP TABLE lesson_v5_rows;
DROP TABLE lesson_v5_notes;
DROP TABLE lesson_v5_keys;
