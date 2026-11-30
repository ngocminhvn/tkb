use super::{Exam, Lesson};
use chrono::NaiveDate;
use std::{collections::HashMap, hash::Hash};

pub(super) const NEW: i32 = 1 << 4;
pub(super) const CHANGED: i32 = 1 << 5;
pub(super) const CANCELED: i32 = 1 << 6;

fn upcoming(date: &str, today: &str) -> bool {
    NaiveDate::parse_from_str(date, "%Y-%m-%d").is_ok() && date >= today
}

// Match exact slots first. A unique remaining identity may have moved.
// Ambiguous repeated identities cannot establish which slot moved.
fn diff<'a, T: 'a, Slot: Eq + Hash, Identity: Eq + Hash>(
    previous: impl Iterator<Item = &'a T>,
    incoming: impl Iterator<Item = &'a T>,
    slot: impl Fn(&'a T) -> Slot,
    identity: impl Fn(&'a T) -> Identity,
    classify: impl Fn(Option<&T>, Option<&T>) -> i32,
) -> i32 {
    let mut previous: HashMap<_, _> = previous.map(|row| (slot(row), row)).collect();
    let mut unmatched = Vec::new();
    let mut flags = 0;
    for row in incoming {
        if let Some(old) = previous.remove(&slot(row)) {
            flags |= classify(Some(old), Some(row));
        } else {
            unmatched.push(row);
        }
    }
    let mut groups: HashMap<_, (Vec<_>, Vec<_>)> = HashMap::new();
    for row in previous.into_values() {
        groups.entry(identity(row)).or_default().0.push(row);
    }
    for row in unmatched {
        groups.entry(identity(row)).or_default().1.push(row);
    }
    for (old, new) in groups.into_values() {
        if let ([before], [after]) = (old.as_slice(), new.as_slice()) {
            flags |= classify(Some(before), Some(after));
        } else {
            for row in old {
                flags |= classify(Some(row), None);
            }
            for row in new {
                flags |= classify(None, Some(row));
            }
        }
    }
    flags
}

pub(super) fn lessons(previous: &[Lesson], incoming: &[Lesson], today: &str) -> i32 {
    // An unresolved date could represent an existing lesson that lost its date.
    // Keep the cache behavior and suppress notices for that batch.
    if incoming.iter().any(|row| {
        !upcoming(&row.ngay_hoc, today) || row.ma_mon.is_empty() || row.tiet_bat_dau <= 0
    }) {
        return 0;
    }
    diff(
        previous.iter().filter(|row| upcoming(&row.ngay_hoc, today)),
        incoming.iter(),
        |row| row.id_tkb.as_str(),
        |row| {
            (
                row.id_tkb.splitn(7, ':').nth(6).unwrap_or(&row.id_tkb),
                row.ma_mon.as_str(),
            )
        },
        |old, new| match (old, new) {
            (Some(old), Some(new))
                if old.ngay_hoc != new.ngay_hoc
                    || old.tiet_bat_dau != new.tiet_bat_dau
                    || old.so_tiet != new.so_tiet
                    || old.ma_phong != new.ma_phong
                    || old.ten_giang_vien != new.ten_giang_vien
                    || old.ma_mon != new.ma_mon
                    || old.ten_mon != new.ten_mon
                    || old.ten_lop != new.ten_lop
                    || old.ma_nhom != new.ma_nhom =>
            {
                CHANGED
            }
            (Some(_), None) => CANCELED,
            (None, Some(_)) => NEW,
            _ => 0,
        },
    )
}

pub(super) fn exams(previous: &[Exam], incoming: &[Exam], today: &str) -> i32 {
    if incoming
        .iter()
        .any(|row| row.ma_mon.is_empty() || (!row.is_hoan_thi && !upcoming(&row.ngay_thi, today)))
    {
        return 0;
    }
    diff(
        previous
            .iter()
            .filter(|row| row.is_hoan_thi || upcoming(&row.ngay_thi, today)),
        incoming.iter(),
        |row| {
            (
                row.ma_mon.as_str(),
                row.ngay_thi.as_str(),
                row.gio_bat_dau.as_str(),
                row.so_bao_danh.as_str(),
                row.ma_phong.as_str(),
                row.is_hoan_thi,
            )
        },
        |row| row.ma_mon.as_str(),
        |old, new| match (old, new) {
            (Some(old), Some(new)) if !old.is_hoan_thi && new.is_hoan_thi => CANCELED,
            (Some(old), Some(new))
                if !new.is_hoan_thi
                    && (old.is_hoan_thi
                        || old.ngay_thi != new.ngay_thi
                        || old.gio_bat_dau != new.gio_bat_dau
                        || old.ma_phong != new.ma_phong
                        || old.dia_diem_thi != new.dia_diem_thi
                        || old.so_phut != new.so_phut
                        || old.hinh_thuc_thi != new.hinh_thuc_thi
                        || old.so_bao_danh != new.so_bao_danh
                        || old.ghi_chu_sv != new.ghi_chu_sv
                        || old.ten_mon != new.ten_mon) =>
            {
                CHANGED
            }
            (Some(old), None) if !old.is_hoan_thi => CANCELED,
            (None, Some(new)) if !new.is_hoan_thi => NEW,
            _ => 0,
        },
    )
}
