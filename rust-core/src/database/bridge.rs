//! Checked handles avoid exposing native pointers to Kotlin. All access and
//! close operations share the same lock; close cannot race a query/use-after-free.
use super::*;
use std::{
    collections::HashMap,
    sync::{Mutex, OnceLock},
};
#[derive(Default)]
struct Handles {
    next: i64,
    databases: HashMap<i64, Database>,
}
fn handles() -> &'static Mutex<Handles> {
    static HANDLES: OnceLock<Mutex<Handles>> = OnceLock::new();
    HANDLES.get_or_init(|| Mutex::new(Handles::default()))
}
pub(crate) fn open(path: &str) -> Result<i64> {
    let mut handles = handles()
        .lock()
        .map_err(|_| rusqlite::Error::InvalidQuery)?;
    let next = handles
        .next
        .checked_add(1)
        .ok_or(rusqlite::Error::InvalidQuery)?;
    let db = Database::open(path)?;
    handles.next = next;
    handles.databases.insert(next, db);
    Ok(next)
}
pub(crate) fn close(handle: i64) -> Result<()> {
    handles()
        .lock()
        .map_err(|_| rusqlite::Error::InvalidQuery)?
        .databases
        .remove(&handle)
        .ok_or(rusqlite::Error::InvalidQuery)?;
    Ok(())
}
pub(crate) fn cache(handle: i64, semester: i32) -> Result<Vec<u8>> {
    with_database(handle, |db| super::wire::cache(db, semester))
}
pub(super) fn schedule_snapshot(handle: i64, terms: &[i32]) -> Result<Vec<u8>> {
    with_database(handle, |db| {
        let (periods, timetable) = db.schedule_snapshot(terms)?;
        super::batch::timetable(&periods, &timetable.weeks, &timetable.lessons)
    })
}

pub(super) fn live_terms(handle: i64, today: &str) -> Result<Vec<i32>> {
    with_database(handle, |db| db.live_terms(today))
}

pub(super) fn exam_snapshot(handle: i64, terms: &[i32]) -> Result<Vec<u8>> {
    with_database(handle, |db| super::batch::exams(&db.exam_snapshot(terms)?))
}

pub(super) fn exam_snapshot_count(handle: i64, terms: &[i32]) -> Result<i64> {
    with_database(handle, |db| db.exam_snapshot_count(terms))
}

pub(super) fn prune_old_terms(handle: i64, terms: &[i32], today: &str) -> Result<i32> {
    with_database(handle, |db| db.prune_old_terms(terms, today))
}

pub(super) fn commit_portal_timetable(
    handle: i64,
    semester: i32,
    periods: &[Period],
    weeks: &[Week],
    lessons: &[Lesson],
    use_current_periods: bool,
) -> Result<i32> {
    with_database(handle, |db| db.commit_portal_timetable(semester, periods, weeks, lessons, use_current_periods))
}

pub(crate) fn notes(handle: i64) -> Result<Vec<u8>> {
    with_database(handle, |db| super::wire::notes(db))
}
pub(crate) fn edit_note(
    handle: i64,
    operation: i32,
    id: &str,
    text: &str,
    timestamp: i64,
) -> Result<bool> {
    with_database(handle, |db| {
        let changed = match operation {
            0 => db.connection.execute(
                "INSERT INTO lesson_notes(lessonId, note, updatedAt) VALUES (?1, ?2, ?3)
                 ON CONFLICT(lessonId) DO UPDATE SET note=excluded.note, updatedAt=excluded.updatedAt
                 WHERE lesson_notes.note<>excluded.note",
                rusqlite::params![id, text, timestamp],
            )?,
            1 => db.connection.execute("DELETE FROM lesson_notes WHERE lessonId=?1", [id])?,
            2 => db.connection.execute("DELETE FROM lesson_notes WHERE updatedAt < ?1", [timestamp])?,
            3 => db.connection.execute("DELETE FROM lesson_notes", [])?,
            _ => return Err(rusqlite::Error::InvalidQuery),
        };
        Ok(changed != 0)
    })
}
fn with_database<T>(handle: i64, f: impl FnOnce(&mut Database) -> Result<T>) -> Result<T> {
    let mut handles = handles()
        .lock()
        .map_err(|_| rusqlite::Error::InvalidQuery)?;
    f(handles
        .databases
        .get_mut(&handle)
        .ok_or(rusqlite::Error::InvalidQuery)?)
}
pub(crate) fn query(handle: i64, op: i32, semester: i32, week: i32, date: &str) -> Result<Vec<u8>> {
    with_database(handle, |db| {
        use super::batch;
        match op {
            1 => batch::timetable(&db.periods()?, &[], &[]),
            2 => batch::timetable(&[], &db.weeks(semester)?, &[]),
            3 => batch::timetable(&[], &[], &db.semester_lessons(semester)?),
            4 => batch::timetable(&[], &[], &db.lessons(semester, week)?),
            5 => batch::timetable(&[], &[], &db.lessons_on(date)?),
            6 => batch::exams(&db.exams_on(date)?),
            7 => batch::timetable(&[], &[], &db.reminder_lessons_on(semester, date)?),
            8 => batch::exams(&db.reminder_exams_on(semester, date)?),
            9 => batch::exams(&db.exams(semester)?),
            10 => super::wire::cache(db, semester),
            11 | 12 => {
                let n = if op == 11 {
                    db.week_count(semester)?
                } else {
                    db.exam_count(semester)?
                };
                let n = i32::try_from(n).map_err(|_| rusqlite::Error::InvalidQuery)?;
                let mut out = b"TKB1C".to_vec();
                out.extend_from_slice(&n.to_be_bytes());
                Ok(out)
            }
            _ => Err(rusqlite::Error::InvalidQuery),
        }
    })
}
pub(crate) fn execute(
    handle: i64,
    op: i32,
    semester: i32,
    midterm: bool,
    payload: &[u8],
) -> Result<i64> {
    with_database(handle, |db| {
        use super::batch;
        match op {
            1..=3 | 5 => {
                let (p, w, l) = batch::read_timetable(payload)?;
                match op {
                    1 => db.insert_periods(&p)?,
                    2 => db.insert_weeks(&w)?,
                    3 => db.insert_lessons(&l)?,
                    _ => db.replace_timetable(semester, &p, &w, &l)?,
                }
            }
            4 | 6 | 7 => {
                let rows = batch::read_exams(payload)?;
                match op {
                    4 => db.insert_exams(&rows)?,
                    6 => db.replace_exams(semester, &rows)?,
                    _ => db.replace_exams_by_type(semester, midterm, &rows)?,
                }
            }
            8 => db.delete_periods()?,
            9 => db.delete_weeks(semester)?,
            10 => db.delete_lessons(semester)?,
            11 => db.delete_exams(semester)?,
            12 => db.delete_exams_by_type(semester, midterm)?,
            13 => {
                return db
                    .remove_legacy_sample_exams_if_exact(semester)
                    .map(i64::from)
            }
            14 => {
                let rows = batch::read_exams(payload)?;
                if rows.is_empty() {
                    return Ok(0);
                }
                db.replace_exams_by_type(semester, midterm, &rows)?;
                return Ok(1);
            }
            _ => return Err(rusqlite::Error::InvalidQuery),
        }
        Ok(0)
    })
}

pub(crate) fn commit_exam_pages(
    handle: i64,
    semester: i32,
    midterm: bool,
    pages: impl IntoIterator<Item = Result<Vec<u8>>>,
    today: &str,
) -> Result<i32> {
    let today = chrono::NaiveDate::parse_from_str(today, "%Y-%m-%d").map_err(|_| rusqlite::Error::InvalidQuery)?;
    let mut seen = std::collections::HashSet::new();
    let mut exams = Vec::new();
    for page in pages {
        for row in super::batch::read_exams(&page?)? {
            if row.hoc_ky != semester || row.is_giua_ky != midterm {
                return Err(rusqlite::Error::InvalidQuery);
            }
            let key = (row.is_hoan_thi, row.ma_mon.clone(), row.ngay_thi.clone(),
                row.gio_bat_dau.clone(), row.so_bao_danh.clone(), row.ma_phong.clone());
            if seen.insert(key) {
                if exams.len() == 100_000 {
                    return Err(rusqlite::Error::InvalidQuery);
                }
                exams.push(row);
            }
        }
    }
    with_database(handle, |db| {
        if exams.is_empty() {
            return Ok(0);
        }
        exams.retain(|exam| exam.is_hoan_thi ||
            !chrono::NaiveDate::parse_from_str(&exam.ngay_thi, "%Y-%m-%d").is_ok_and(|date| date < today));
        if exams.is_empty() {
            return Ok(1);
        }
        Ok(if db.commit_portal_exams(semester, midterm, &exams)? { 2 } else { 1 })
    })
}
