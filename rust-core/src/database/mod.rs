//! rusqlite backend for the existing tkb.db. Not enabled in Android until the
//! JNI/Flow adapter and installed-APK upgrade tests have been verified.
//! A connection is owned by one worker; do not run these blocking calls on UI.
pub(crate) mod bridge;
mod schedule_diff;
mod wire;
mod jni;
mod records;
mod batch;
use records::{insert, query};
pub use records::{Exam, Lesson, LessonNote, Period, Week};
use rusqlite::{params, Connection, OpenFlags, Result, TransactionBehavior};
use std::{collections::HashMap, path::Path, time::Duration};
use chrono::NaiveDate;

const V1: &str = include_str!("v1.sql");
const V2: &str = include_str!("v2.sql");
const V3: &str = include_str!("v3.sql");
const V4: &str = include_str!("v4.sql");
const V5: &str = include_str!("v5.sql");

#[derive(Debug, PartialEq, Eq)]
pub struct CachedTimetable {
    pub weeks: Vec<Week>,
    pub lessons: Vec<Lesson>,
}

pub struct Database {
    connection: Connection,
}

impl Database {
    /// Open exactly the path provided by Android's Context.getDatabasePath.
    /// SQLite reads committed WAL data from prior Room installations itself.
    /// Never copy just the main DB file or delete its WAL/SHM companions.
    pub fn open(path: impl AsRef<Path>) -> Result<Self> {
        let connection = Connection::open_with_flags(
            path,
            OpenFlags::SQLITE_OPEN_READ_WRITE | OpenFlags::SQLITE_OPEN_CREATE,
        )?;
        Self::initialize(connection)
    }

    pub fn in_memory() -> Result<Self> {
        Self::initialize(Connection::open_in_memory()?)
    }

    fn initialize(mut connection: Connection) -> Result<Self> {
        connection.busy_timeout(Duration::from_secs(5))?;
        // IMMEDIATE serializes version checks and migration against other opens.
        let tx = connection.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let version: i32 = tx.pragma_query_value(None, "user_version", |row| row.get(0))?;
        if !(0..=5).contains(&version) {
            return Err(rusqlite::Error::InvalidQuery);
        }
        if version == 0 {
            // Refuse unversioned databases containing user tables. Treating one
            // as a fresh install could silently accept incompatible data.
            let tables: i64 = tx.query_row(
                "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'",
                [], |row| row.get(0),
            )?;
            if tables != 0 {
                return Err(rusqlite::Error::InvalidQuery);
            }
            tx.execute_batch(V1)?;
        }
        if version < 2 {
            tx.execute_batch(V2)?;
        }
        if version < 3 {
            tx.execute_batch(V3)?;
        }
        if version < 4 {
            tx.execute_batch(V4)?;
        }
        validate_schema(&tx)?;
        if version < 5 {
            // V5 changes key semantics while keeping the same physical tables
            // and wire layout. An old v4 APK cannot safely write these keys.
            migrate_lesson_occurrences(&tx)?;
            tx.execute_batch("DROP TABLE IF EXISTS room_master_table")?;
            tx.pragma_update(None, "user_version", 5)?;
        }
        tx.commit()?;
        Ok(Self { connection })
    }

    pub(crate) fn next_widget_lesson(
        &self, now: &str, now_minutes: i32,
    ) -> Result<Option<(String, String, String, String)>> {
        let mut stmt = self.connection.prepare(
            "SELECT l.tenMon, l.ngayHoc, p.gioBatDau, l.maPhong
             FROM lessons l JOIN periods p ON p.tiet=l.tietBatDau
             WHERE l.ngayHoc >= ?1 ORDER BY l.ngayHoc, l.tietBatDau, l.idTkb",
        )?;
        let mut rows = stmt.query([now])?;
        while let Some(row) = rows.next()? {
            let date: String = row.get(1)?;
            let start: String = row.get(2)?;
            if chrono::NaiveDate::parse_from_str(&date, "%Y-%m-%d").is_ok()
                && crate::parse_hhmm_minutes(&start).is_some_and(|minute| date.as_str() > now || minute > now_minutes)
            {
                return Ok(Some((row.get(0)?, date, start, row.get(3)?)));
            }
        }
        Ok(None)
    }

    pub fn periods(&self) -> Result<Vec<Period>> {
        query(&self.connection, "ORDER BY tiet ASC", [])
    }
    pub fn weeks(&self, semester: i32) -> Result<Vec<Week>> {
        query(
            &self.connection,
            "WHERE hocKy=?1 ORDER BY tuanHocKy ASC",
            [semester],
        )
    }
    pub fn semester_lessons(&self, semester: i32) -> Result<Vec<Lesson>> {
        query(
            &self.connection,
            "WHERE hocKy=?1 ORDER BY ngayHoc ASC",
            [semester],
        )
    }
    pub fn lessons(&self, semester: i32, week: i32) -> Result<Vec<Lesson>> {
        query(
            &self.connection,
            "WHERE hocKy=?1 AND tuanHocKy=?2 ORDER BY ngayHoc ASC, tietBatDau ASC",
            [semester, week],
        )
    }
    pub fn cached_timetable(&mut self, semester: i32) -> Result<CachedTimetable> {
        let tx = self.connection.transaction()?;
        let weeks = query(&tx, "WHERE hocKy=?1 ORDER BY tuanHocKy ASC", [semester])?;
        let lessons = query(&tx, "WHERE hocKy=?1 ORDER BY ngayHoc ASC", [semester])?;
        tx.commit()?;
        Ok(CachedTimetable { weeks, lessons })
    }
    pub(super) fn schedule_snapshot(
        &mut self,
        terms: &[i32],
    ) -> Result<(Vec<Period>, CachedTimetable)> {
        let tx = self.connection.transaction()?;
        let periods = query(&tx, "ORDER BY tiet", [])?;
        let mut weeks: Vec<Week> = semester_rows(&tx, terms, "hocKy, tuanHocKy")?;
        let mut lessons: Vec<Lesson> = semester_rows(&tx, terms, "hocKy, ngayHoc")?;
        if terms.len() > 1 {
            let mut ids = HashMap::new();
            let mut merged = std::collections::BTreeMap::<i32, Week>::new();
            for mut week in weeks {
                let start = crate::normalize_date(&week.ngay_bat_dau);
                let Ok(id) = start.replace('-', "").parse::<i32>() else { continue };
                ids.insert((week.hoc_ky, week.tuan_hoc_ky), id);
                week.tuan_hoc_ky = id;
                week.ngay_bat_dau = start;
                week.ngay_ket_thuc = crate::normalize_date(&week.ngay_ket_thuc);
                merged.entry(id).and_modify(|previous| {
                    if week.ngay_ket_thuc > previous.ngay_ket_thuc {
                        previous.ngay_ket_thuc.clone_from(&week.ngay_ket_thuc);
                    }
                }).or_insert(week);
            }
            weeks = merged.into_values().collect();
            for lesson in &mut lessons {
                if let Some(id) = ids.get(&(lesson.hoc_ky, lesson.tuan_hoc_ky)) {
                    lesson.tuan_hoc_ky = *id;
                }
            }
        }
        tx.commit()?;
        Ok((periods, CachedTimetable { weeks, lessons }))
    }

    pub(super) fn live_terms(&self, today: &str) -> Result<Vec<i32>> {
        let mut statement = self.connection.prepare_cached(
            "SELECT hocKy FROM weeks WHERE ngayKetThuc >= ?1 AND ngayKetThuc < '9999'
             UNION SELECT hocKy FROM lessons WHERE ngayHoc >= ?1 AND ngayHoc < '9999'
             UNION SELECT hocKy FROM exams WHERE ngayThi >= ?1 AND ngayThi < '9999'
             ORDER BY hocKy",
        )?;
        let terms = statement.query_map([today], |row| row.get(0))?.collect();
        terms
    }

    pub(super) fn exam_snapshot(&self, terms: &[i32]) -> Result<Vec<Exam>> {
        semester_rows(&self.connection, terms, "hocKy, ngayThi, gioBatDau, id")
    }

    pub(super) fn exam_snapshot_count(&self, terms: &[i32]) -> Result<i64> {
        if terms.is_empty() {
            return Ok(0);
        }
        let placeholders = vec!["?"; terms.len()].join(",");
        let sql = format!("SELECT COUNT(*), COUNT(CASE WHEN isHoanThi=0 THEN 1 END) FROM exams WHERE hocKy IN ({placeholders})");
        self.connection.prepare_cached(&sql)?.query_row(rusqlite::params_from_iter(terms), |row| {
            let total: i32 = row.get(0)?;
            let regular: i32 = row.get(1)?;
            Ok((i64::from(total) << 32) | i64::from(regular))
        })
    }

    /// Cleanup is called only after a complete verified catalog and a nonempty
    /// current timetable. Keep undated/postponed exams and new events in old terms.
    pub(super) fn prune_old_terms(&mut self, terms: &[i32], today: &str) -> Result<i32> {
        let today = NaiveDate::parse_from_str(today, "%Y-%m-%d")
            .map_err(|_| rusqlite::Error::InvalidQuery)?;
        let tx = self.connection.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let mut changed = 0;
        let past = |date: &str| {
            NaiveDate::parse_from_str(&crate::normalize_date(date), "%Y-%m-%d")
                .is_ok_and(|date| date < today)
        };
        let mut delete_lesson = tx.prepare_cached("DELETE FROM lessons WHERE idTkb=?1")?;
        let mut delete_exam = tx.prepare_cached("DELETE FROM exams WHERE id=?1")?;
        let mut delete_week = tx.prepare_cached(
            "DELETE FROM weeks WHERE hocKy=?1 AND tuanHocKy=?2 AND NOT EXISTS (
             SELECT 1 FROM lessons WHERE hocKy=?1 AND tuanHocKy=?2)",
        )?;
        for &term in terms {
            let mut lessons = tx.prepare_cached("SELECT idTkb, ngayHoc FROM lessons WHERE hocKy=?1")?;
            let mut exams = tx.prepare_cached("SELECT id, ngayThi FROM exams WHERE hocKy=?1 AND isHoanThi=0")?;
            let mut weeks = tx.prepare_cached("SELECT tuanHocKy, ngayKetThuc FROM weeks WHERE hocKy=?1")?;
            // Finish scanning each index before deleting from that table.
            for id in past_ids::<String>(&mut lessons, term, &past)? {
                if delete_lesson.execute([id])? != 0 { changed |= 2; }
            }
            for id in past_ids::<i64>(&mut exams, term, &past)? {
                if delete_exam.execute([id])? != 0 { changed |= 4; }
            }
            for week in past_ids::<i32>(&mut weeks, term, &past)? {
                if delete_week.execute(params![term, week])? != 0 { changed |= 1; }
            }
        }
        drop((delete_lesson, delete_exam, delete_week));
        tx.commit()?;
        Ok(changed)
    }

    pub fn lessons_on(&self, date: &str) -> Result<Vec<Lesson>> {
        let start_date = crate::normalize_date(date);
        let next_date = crate::move_calendar_day(&start_date, 1)
            .unwrap_or_else(|| format!("{start_date}\u{ffff}"));
        query(
            &self.connection,
            "WHERE ngayHoc >= ?1 AND ngayHoc < ?2 ORDER BY tietBatDau ASC",
            params![start_date, next_date],
        )
    }
    pub fn exams_on(&self, date: &str) -> Result<Vec<Exam>> {
        let start_date = crate::normalize_date(date);
        let next_date = crate::move_calendar_day(&start_date, 1)
            .unwrap_or_else(|| format!("{start_date}\u{ffff}"));
        query(
            &self.connection,
            "WHERE ngayThi >= ?1 AND ngayThi < ?2 AND isHoanThi=0 ORDER BY gioBatDau ASC",
            params![start_date, next_date],
        )
    }
    pub fn reminder_lessons_on(&self, semester: i32, date: &str) -> Result<Vec<Lesson>> {
        let start_date = crate::normalize_date(date);
        let next_date = crate::move_calendar_day(&start_date, 1)
            .unwrap_or_else(|| format!("{start_date}\u{ffff}"));
        query(
            &self.connection,
            "WHERE hocKy=?1 AND ngayHoc >= ?2 AND ngayHoc < ?3 ORDER BY tietBatDau ASC",
            params![semester, start_date, next_date],
        )
    }
    pub fn reminder_exams_on(&self, semester: i32, date: &str) -> Result<Vec<Exam>> {
        let start_date = crate::normalize_date(date);
        let next_date = crate::move_calendar_day(&start_date, 1)
            .unwrap_or_else(|| format!("{start_date}\u{ffff}"));
        query(
            &self.connection,
            "WHERE hocKy=?1 AND ngayThi >= ?2 AND ngayThi < ?3 AND isHoanThi=0 ORDER BY gioBatDau ASC",
            params![semester, start_date, next_date],
        )
    }
    pub fn exams(&self, semester: i32) -> Result<Vec<Exam>> {
        query(
            &self.connection,
            "WHERE hocKy=?1 ORDER BY ngayThi ASC, gioBatDau ASC",
            [semester],
        )
    }
    pub fn lesson_notes(&self) -> Result<Vec<LessonNote>> {
        query(&self.connection, "ORDER BY updatedAt DESC", [])
    }
    pub fn week_count(&self, semester: i32) -> Result<i64> {
        self.connection.query_row(
            "SELECT COUNT(*) FROM weeks WHERE hocKy=?1",
            [semester],
            |row| row.get(0),
        )
    }
    pub fn exam_count(&self, semester: i32) -> Result<i64> {
        self.connection.query_row(
            "SELECT COUNT(*) FROM exams WHERE hocKy=?1",
            [semester],
            |row| row.get(0),
        )
    }
    pub fn insert_periods(&mut self, rows: &[Period]) -> Result<()> {
        self.insert_rows(rows)
    }
    pub fn insert_weeks(&mut self, rows: &[Week]) -> Result<()> {
        self.insert_rows(rows)
    }
    pub fn insert_lessons(&mut self, rows: &[Lesson]) -> Result<()> {
        self.insert_rows(rows)
    }
    pub fn insert_exams(&mut self, rows: &[Exam]) -> Result<()> {
        self.insert_rows(rows)
    }
    fn insert_rows<T: records::Record>(&mut self, rows: &[T]) -> Result<()> {
        let tx = self
            .connection
            .transaction_with_behavior(TransactionBehavior::Immediate)?;
        insert(&tx, rows)?;
        tx.commit()
    }
    pub fn upsert_lesson_note(&mut self, row: &LessonNote) -> Result<()> {
        self.insert_rows(std::slice::from_ref(row))
    }
    pub fn delete_lesson_note(&self, lesson_id: &str) -> Result<()> {
        self.connection
            .execute("DELETE FROM lesson_notes WHERE lessonId=?1", [lesson_id])?;
        Ok(())
    }
    pub fn clear_all_lesson_notes(&self) -> Result<()> {
        self.connection.execute("DELETE FROM lesson_notes", [])?;
        Ok(())
    }
    pub fn clear_old_lesson_notes(&self, cutoff: i64) -> Result<()> {
        self.connection
            .execute("DELETE FROM lesson_notes WHERE updatedAt < ?1", [cutoff])?;
        Ok(())
    }
    pub fn delete_lessons(&self, semester: i32) -> Result<()> {
        self.connection
            .execute("DELETE FROM lessons WHERE hocKy=?1", [semester])?;
        Ok(())
    }
    pub fn delete_weeks(&self, semester: i32) -> Result<()> {
        self.connection
            .execute("DELETE FROM weeks WHERE hocKy=?1", [semester])?;
        Ok(())
    }
    pub fn delete_periods(&self) -> Result<()> {
        self.connection.execute("DELETE FROM periods", [])?;
        Ok(())
    }
    pub fn delete_exams(&self, semester: i32) -> Result<()> {
        self.connection
            .execute("DELETE FROM exams WHERE hocKy=?1", [semester])?;
        Ok(())
    }
    pub fn delete_exams_by_type(&self, semester: i32, midterm: bool) -> Result<()> {
        self.connection.execute(
            "DELETE FROM exams WHERE hocKy=?1 AND isGiuaKy=?2",
            params![semester, midterm],
        )?;
        Ok(())
    }
    /// Caller must validate the portal response before entering this transaction.
    /// Notes intentionally remain independent of replaced timetable rows.
    pub fn replace_timetable(
        &mut self,
        semester: i32,
        periods: &[Period],
        weeks: &[Week],
        lessons: &[Lesson],
    ) -> Result<()> {
        if weeks.iter().any(|row| row.hoc_ky != semester)
            || lessons.iter().any(|row| row.hoc_ky != semester)
        {
            return Err(rusqlite::Error::InvalidQuery);
        }
        let tx = self
            .connection
            .transaction_with_behavior(TransactionBehavior::Immediate)?;
        tx.execute("DELETE FROM lessons WHERE hocKy=?1", [semester])?;
        tx.execute("DELETE FROM weeks WHERE hocKy=?1", [semester])?;
        // Old terms can legitimately have no future lessons after filtering.
        // Do not overwrite the shared time grid with an empty historical term.
        if !periods.is_empty() && !lessons.is_empty() {
            tx.execute("DELETE FROM periods", [])?;
            insert(&tx, periods)?;
        }
        insert(&tx, weeks)?;
        insert(&tx, lessons)?;
        tx.commit()
    }
    /// The low three result bits correspond to weeks, lessons and periods.
    pub(super) fn commit_portal_timetable(
        &mut self,
        semester: i32,
        periods: &[Period],
        weeks: &[Week],
        lessons: &[Lesson],
        policy: (&str, bool),
    ) -> Result<i32> {
        let (today, use_current_periods) = policy;
        if weeks.iter().any(|row| row.hoc_ky != semester)
            || lessons.iter().any(|row| row.hoc_ky != semester)
        {
            return Err(rusqlite::Error::InvalidQuery);
        }
        let tx = self.connection.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let old_weeks: Vec<Week> = query(&tx, "WHERE hocKy=?1 ORDER BY tuanHocKy", [semester])?;
        let old_lessons: Vec<Lesson> = query(&tx, "WHERE hocKy=?1 ORDER BY idTkb", [semester])?;
        let mut new_weeks: Vec<_> = weeks.iter().collect();
        new_weeks.sort_by_key(|row| row.tuan_hoc_ky);
        let mut new_lessons: Vec<_> = lessons.iter().collect();
        new_lessons.sort_by_key(|row| row.id_tkb.as_str());
        let weeks_changed = !old_weeks.iter().eq(new_weeks);
        let lessons_changed = !old_lessons.iter().eq(new_lessons);
        let periods_changed = if periods.is_empty() || lessons.is_empty() {
            false
        } else {
            let old_periods: Vec<Period> = query(&tx, "ORDER BY tiet", [])?;
            let mut new_periods: Vec<_> = periods.iter().collect();
            new_periods.sort_by_key(|row| row.tiet);
            (use_current_periods || old_periods.is_empty()) && !old_periods.iter().eq(new_periods)
        };
        if weeks_changed {
            tx.execute("DELETE FROM weeks WHERE hocKy=?1", [semester])?;
            insert(&tx, weeks)?;
        }
        if lessons_changed {
            tx.execute("DELETE FROM lessons WHERE hocKy=?1", [semester])?;
            insert(&tx, lessons)?;
        }
        if periods_changed {
            tx.execute("DELETE FROM periods", [])?;
            insert(&tx, periods)?;
        }
        let notice = if lessons_changed { schedule_diff::lessons(&old_lessons, lessons, today) } else { 0 }
            | if periods_changed && !old_lessons.is_empty() { schedule_diff::CHANGED } else { 0 };
        tx.commit()?;
        Ok(notice | i32::from(weeks_changed) | (i32::from(lessons_changed) << 1) | (i32::from(periods_changed) << 2))
    }

    pub(super) fn commit_portal_exams(
        &mut self,
        semester: i32,
        midterm: bool,
        exams: &[Exam],
        today: &str,
    ) -> Result<i32> {
        let tx = self.connection.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let mut previous: Vec<Exam> = query(&tx, "WHERE hocKy=?1 AND isGiuaKy=?2 ORDER BY id",
            params![semester, midterm])?;
        // Portal rows do not specify a saved SQLite row ID.
        for row in &mut previous {
            row.id = 0;
        }
        let mut incoming: Vec<_> = exams.iter().collect();
        incoming.sort_unstable();
        previous.sort_unstable();
        if previous.iter().eq(incoming) {
            return Ok(1);
        }
        tx.execute("DELETE FROM exams WHERE hocKy=?1 AND isGiuaKy=?2", params![semester, midterm])?;
        insert(&tx, exams)?;
        let notice = schedule_diff::exams(&previous, exams, today);
        tx.commit()?;
        Ok(2 | notice)
    }

    pub fn replace_exams(&mut self, semester: i32, exams: &[Exam]) -> Result<()> {
        self.replace_exam_rows(semester, None, exams)
    }
    pub fn replace_exams_by_type(
        &mut self,
        semester: i32,
        midterm: bool,
        exams: &[Exam],
    ) -> Result<()> {
        self.replace_exam_rows(semester, Some(midterm), exams)
    }
    fn replace_exam_rows(
        &mut self,
        semester: i32,
        midterm: Option<bool>,
        exams: &[Exam],
    ) -> Result<()> {
        if exams
            .iter()
            .any(|row| row.hoc_ky != semester || midterm.is_some_and(|kind| row.is_giua_ky != kind))
        {
            return Err(rusqlite::Error::InvalidQuery);
        }
        let tx = self
            .connection
            .transaction_with_behavior(TransactionBehavior::Immediate)?;
        if let Some(kind) = midterm {
            tx.execute(
                "DELETE FROM exams WHERE hocKy=?1 AND isGiuaKy=?2",
                params![semester, kind],
            )?;
        } else {
            tx.execute("DELETE FROM exams WHERE hocKy=?1", [semester])?;
        }
        insert(&tx, exams)?;
        tx.commit()
    }
    pub fn remove_legacy_sample_exams_if_exact(&mut self, semester: i32) -> Result<bool> {
        let tx = self
            .connection
            .transaction_with_behavior(TransactionBehavior::Immediate)?;
        let exams: Vec<Exam> = query(&tx, "WHERE hocKy=?1", [semester])?;
        let fixture = [
            "B103BC1|2026-11-08|14:25|THECHAT|002",
            "MEC0347|2026-11-12|07:00|DOT1|MEC0347_61TDH8_02",
            "BAS203|2026-11-15|07:00|DOT1|BAS203_61TDH8_01",
            "TEE0220|2026-11-18|12:45|DOT1|TEE0220_61TDH8_02",
            "ELE309|2026-11-25|10:45|DOT1|ELE309_61TDH8_02",
            "ELE201|2026-11-30|10:45|DOT1|ELE201_61TDH8_02",
        ];
        let keys: std::collections::HashSet<_> = exams
            .iter()
            .map(|e| {
                format!(
                    "{}|{}|{}|{}|{}",
                    e.ma_mon, e.ngay_thi, e.gio_bat_dau, e.dot_thi, e.so_bao_danh
                )
            })
            .collect();
        let exact = exams.len() == fixture.len()
            && !exams.iter().any(|e| e.is_giua_ky || e.is_hoan_thi)
            && fixture.iter().all(|key| keys.contains(*key));
        if exact {
            tx.execute("DELETE FROM exams WHERE hocKy=?1", [semester])?;
        }
        tx.commit()?;
        Ok(exact)
    }
}

/// Rewrite only legacy lesson and note keys, in the caller's migration transaction.
/// The v4 cache contains at most one row for a raw ID; that exact row is
/// the only safe destination for its old note. Never infer other occurrences.
fn past_ids<T: rusqlite::types::FromSql>(
    statement: &mut rusqlite::Statement<'_>,
    term: i32,
    past: impl Fn(&str) -> bool,
) -> Result<Vec<T>> {
    let mut rows = statement.query([term])?;
    let mut ids = Vec::new();
    while let Some(row) = rows.next()? {
        if past(row.get_ref(1)?.as_str()?) {
            ids.push(row.get(0)?);
        }
    }
    Ok(ids)
}

fn semester_rows<R: records::Record>(
    connection: &Connection,
    terms: &[i32],
    order: &str,
) -> Result<Vec<R>> {
    if terms.is_empty() {
        return Ok(Vec::new());
    }
    let placeholders = vec!["?"; terms.len()].join(",");
    query(connection, &format!("WHERE hocKy IN ({placeholders}) ORDER BY {order}"),
        rusqlite::params_from_iter(terms))
}

fn migrate_lesson_occurrences(connection: &Connection) -> Result<()> {
    connection.execute_batch(
        "CREATE TEMP TABLE lesson_v5_keys(
            old_id TEXT PRIMARY KEY NOT NULL,
            new_id TEXT NOT NULL,
            normalized_date TEXT NOT NULL
        )",
    )?;
    let mut select = connection.prepare(
        "SELECT idTkb,hocKy,ngayHoc,tietBatDau FROM lessons",
    )?;
    let old_rows = select
        .query_map([], |row| {
            Ok((
                row.get::<_, String>(0)?,
                row.get::<_, i32>(1)?,
                row.get::<_, String>(2)?,
                row.get::<_, i32>(3)?,
            ))
        })?
        .collect::<Result<Vec<_>>>()?;
    drop(select);
    let mut stage = connection.prepare(
        "INSERT INTO lesson_v5_keys(old_id,new_id,normalized_date) VALUES (?1,?2,?3)",
    )?;
    for (raw_id, semester, date, period) in old_rows {
        let id = crate::portal::lesson_occurrence_id(semester, &raw_id, &date, period);
        let date = crate::normalize_date(&date);
        stage.execute(params![raw_id, id, date])?;
    }
    drop(stage);
    connection.execute_batch(V5)
}

/// Validate required columns, affinities, nullability, PK order and indexes.
/// V5 retains the exact v4 physical columns and indexes, but uses occurrence IDs.
fn validate_schema(connection: &Connection) -> Result<()> {
    let expected = Connection::open_in_memory()?;
    for sql in [V1, V2, V3, V4] {
        expected.execute_batch(sql)?;
    }
    for table in ["periods", "weeks", "lessons", "exams", "lesson_notes"] {
        let columns = |db: &Connection| -> Result<Vec<(String, String, bool, i32)>> {
            let mut statement = db.prepare(&format!("PRAGMA table_info({table})"))?;
            let rows = statement
                .query_map([], |row| {
                    Ok((row.get(1)?, row.get(2)?, row.get(3)?, row.get(5)?))
                })?
                .collect();
            rows
        };
        let actual = columns(connection)?;
        let required = columns(&expected)?;
        if actual.len() != required.len() || required.iter().any(|column| !actual.contains(column))
        {
            return Err(rusqlite::Error::InvalidQuery);
        }
    }
    for (name, columns) in [
        ("index_lessons_hocKy_tuanHocKy", vec!["hocKy", "tuanHocKy"]),
        ("index_lessons_ngayHoc", vec!["ngayHoc"]),
        ("index_exams_hocKy_ngayThi", vec!["hocKy", "ngayThi"]),
        ("index_exams_ngayThi", vec!["ngayThi"]),
    ] {
        let mut statement = connection.prepare(&format!("PRAGMA index_info({name})"))?;
        let actual: Vec<String> = statement
            .query_map([], |row| row.get(2))?
            .collect::<Result<_>>()?;
        if actual != columns {
            return Err(rusqlite::Error::InvalidQuery);
        }
    }
    Ok(())
}


