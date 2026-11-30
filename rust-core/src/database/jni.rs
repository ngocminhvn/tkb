//! JNI errors become exceptions, never empty-success cache responses.
use super::bridge;
use jni::{
    objects::{JObject, JString},
    sys::{jbyteArray, jint, jlong},
    JNIEnv,
};
fn failure(env: &mut JNIEnv<'_>) {
    let _ = env.throw_new(
        "java/lang/IllegalStateException",
        "Native database operation failed",
    );
}
#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_openNative(
    mut env: JNIEnv<'_>,
    _: JObject<'_>,
    path: JString<'_>,
) -> jlong {
    let result = env
        .get_string(&path)
        .ok()
        .and_then(|path| bridge::open(&String::from(path)).ok());
    match result {
        Some(id) => id,
        None => {
            failure(&mut env);
            0
        }
    }
}
#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_closeNative(
    mut env: JNIEnv<'_>,
    _: JObject<'_>,
    handle: jlong,
) {
    if bridge::close(handle).is_err() {
        failure(&mut env);
    }
}
fn bytes(env: &mut JNIEnv<'_>, result: rusqlite::Result<Vec<u8>>) -> jbyteArray {
    match result
        .ok()
        .and_then(|data| env.byte_array_from_slice(&data).ok())
    {
        Some(data) => data.into_raw(),
        None => {
            failure(env);
            std::ptr::null_mut()
        }
    }
}
#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_cacheNative(
    mut env: JNIEnv<'_>,
    _: JObject<'_>,
    handle: jlong,
    semester: jint,
) -> jbyteArray {
    bytes(&mut env, bridge::cache(handle, semester))
}
fn read_terms(env: &JNIEnv<'_>, terms: &jni::objects::JIntArray<'_>) -> rusqlite::Result<Vec<i32>> {
    let invalid = |_| rusqlite::Error::InvalidQuery;
    let length = env.get_array_length(terms).map_err(invalid)? as usize;
    if length > crate::portal::MAX_SEMESTER_TERMS {
        return Err(rusqlite::Error::InvalidQuery);
    }
    let mut values = vec![0; length];
    env.get_int_array_region(terms, 0, &mut values).map_err(invalid)?;
    Ok(values)
}

#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_scheduleSnapshotNative(
    mut env: JNIEnv<'_>,
    _: JObject<'_>,
    handle: jlong,
    terms: jni::objects::JIntArray<'_>,
    exams: jni::sys::jboolean,
) -> jbyteArray {
    let result = read_terms(&env, &terms).and_then(|terms| {
        if exams != 0 {
            bridge::exam_snapshot(handle, &terms)
        } else {
            bridge::schedule_snapshot(handle, &terms)
        }
    });
    bytes(&mut env, result)
}

#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_examCountNative(
    mut env: JNIEnv<'_>,
    _: JObject<'_>,
    handle: jlong,
    terms: jni::objects::JIntArray<'_>,
) -> jlong {
    match read_terms(&env, &terms).and_then(|terms| bridge::exam_snapshot_count(handle, &terms)) {
        Ok(count) => count,
        Err(_) => {
            failure(&mut env);
            0
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_liveTermsNative(
    mut env: JNIEnv<'_>,
    _: JObject<'_>,
    handle: jlong,
    today: JString<'_>,
) -> jni::sys::jintArray {
    let result = env.get_string(&today).map(String::from).ok()
        .and_then(|today| bridge::live_terms(handle, &today).ok())
        .and_then(|terms| {
            let result = env.new_int_array(terms.len().try_into().ok()?).ok()?;
            env.set_int_array_region(&result, 0, &terms).ok()?;
            Some(result.into_raw())
        });
    result.unwrap_or_else(|| {
        failure(&mut env);
        std::ptr::null_mut()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_pruneOldTermsNative(
    mut env: JNIEnv<'_>,
    _: JObject<'_>,
    handle: jlong,
    terms: jni::objects::JIntArray<'_>,
    today: JString<'_>,
) -> jint {
    let result = read_terms(&env, &terms).and_then(|terms| {
        let today = env.get_string(&today).map(String::from).map_err(|_| rusqlite::Error::InvalidQuery)?;
        bridge::prune_old_terms(handle, &terms, &today)
    });
    match result {
        Ok(changed) => changed,
        Err(_) => {
            failure(&mut env);
            0
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_notesNative(
    mut env: JNIEnv<'_>,
    _: JObject<'_>,
    handle: jlong,
) -> jbyteArray {
    bytes(&mut env, bridge::notes(handle))
}
#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_editNoteNative(
    mut env: JNIEnv<'_>,
    _: JObject<'_>,
    handle: jlong,
    operation: jint,
    id: JString<'_>,
    text: JString<'_>,
    timestamp: jlong,
) -> jni::sys::jboolean {
    let id = env.get_string(&id).map(String::from);
    let text = env.get_string(&text).map(String::from);
    if let (Ok(id), Ok(text)) = (id, text) {
        if let Ok(changed) = bridge::edit_note(handle, operation, &id, &text, timestamp) {
            return u8::from(changed);
        }
    }
    failure(&mut env);
    0
}

#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_queryNative(
    mut env: JNIEnv<'_>,
    _: JObject<'_>,
    handle: jlong,
    op: jint,
    semester: jint,
    week: jint,
    date: JString<'_>,
) -> jbyteArray {
    let result = env
        .get_string(&date)
        .map(String::from)
        .ok()
        .and_then(|date| bridge::query(handle, op, semester, week, &date).ok());
    bytes(&mut env, result.ok_or(rusqlite::Error::InvalidQuery))
}
#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_executeNative(
    mut env: JNIEnv<'_>,
    _: JObject<'_>,
    handle: jlong,
    op: jint,
    semester: jint,
    midterm: jni::sys::jboolean,
    payload: jni::objects::JByteArray<'_>,
) -> jlong {
    let result = env
        .convert_byte_array(&payload)
        .ok()
        .and_then(|payload| bridge::execute(handle, op, semester, midterm != 0, &payload).ok());
    match result {
        Some(n) => n,
        None => {
            failure(&mut env);
            0
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_syncPortalTimetableNative(
    env: JNIEnv<'_>,
    receiver: JObject<'_>,
    handle: jlong,
    semester: jint,
    from_date: JString<'_>,
    payload: jni::objects::JByteArray<'_>,
    use_current_periods: jni::sys::jboolean,
) -> jint {
    Java_com_sv_tnu_rust_RustCacheStore_syncPortalTimetableWithChangesNative(env, receiver, handle, semester, from_date, payload, use_current_periods) & 15
}

#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_syncPortalTimetableWithChangesNative(
    mut env: JNIEnv<'_>,
    _: JObject<'_>,
    handle: jlong,
    semester: jint,
    from_date: JString<'_>,
    payload: jni::objects::JByteArray<'_>,
    use_current_periods: jni::sys::jboolean,
) -> jint {
    let (Ok(date), Ok(payload)) = (
        env.get_string(&from_date).map(String::from),
        env.convert_byte_array(&payload),
    ) else {
        failure(&mut env);
        return 0;
    };
    match crate::portal::timetable_database_rows(semester, &date, &payload) {
        Ok(rows) => match bridge::commit_portal_timetable(handle, semester, &rows.periods, &rows.weeks, &rows.lessons, (&date, use_current_periods != 0)) {
            Ok(changes) => changes | (i32::from(rows.lessons.iter().any(|row| {
                chrono::NaiveDate::parse_from_str(&row.ngay_hoc, "%Y-%m-%d").is_ok()
            })) << 3),
            Err(_) => {
                failure(&mut env);
                0
            }
        },
        Err(message) => {
            let _ = env.throw_new("java/lang/IllegalStateException", message);
            0
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_syncPortalExamPagesNative(
    env: JNIEnv<'_>,
    receiver: JObject<'_>,
    handle: jlong,
    semester: jint,
    midterm: jni::sys::jboolean,
    pages: jni::objects::JObjectArray<'_>,
    date: JString<'_>,
) -> jint {
    Java_com_sv_tnu_rust_RustCacheStore_syncPortalExamPagesWithChangesNative(env, receiver, handle, semester, midterm, pages, date) & 3
}

#[no_mangle]
pub extern "system" fn Java_com_sv_tnu_rust_RustCacheStore_syncPortalExamPagesWithChangesNative(
    mut env: JNIEnv<'_>,
    _: JObject<'_>,
    handle: jlong,
    semester: jint,
    midterm: jni::sys::jboolean,
    pages: jni::objects::JObjectArray<'_>,
    date: JString<'_>,
) -> jint {
    let Ok(today) = env.get_string(&date).map(String::from) else {
        failure(&mut env);
        return 0;
    };
    let Ok(count) = env.get_array_length(&pages) else {
        failure(&mut env);
        return 0;
    };
    if count as usize > crate::portal::MAX_EXAM_PAGES {
        failure(&mut env);
        return 0;
    }
    let pages = (0..count).map(|index| {
        let invalid = |_| rusqlite::Error::InvalidQuery;
        let page = env.get_object_array_element(&pages, index).map_err(invalid)?;
        let page = env.auto_local(jni::objects::JByteArray::from(page));
        env.convert_byte_array(&*page).map_err(invalid)
    });
    match bridge::commit_exam_pages(handle, semester, midterm != 0, pages, &today) {
        Ok(committed) => committed,
        Err(_) => {
            failure(&mut env);
            0
        }
    }
}
