//! Offline multiple-choice import parsing and rusqlite persistence.
//! No network, external API calls, or timetable DB access.
use rusqlite::{params, Connection, Result as SqlResult};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::borrow::Cow;
use std::collections::{BTreeSet, HashMap};
use std::fs::File;
use std::io::{BufRead, BufReader, Read};
use std::path::Path;
use std::sync::{Mutex, OnceLock};
use std::time::Duration;

use crate::portal::{binary_count, binary_header, binary_i32, binary_i64, binary_str};

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct QuizQuestion {
    pub prompt: String,
    pub options: Vec<String>,
    pub correct: Vec<usize>, // 0-based; may be empty for manual review
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct QuizQuestionRecord {
    pub id: i64,
    pub prompt: String,
    pub options: Vec<String>,
    pub correct: Vec<usize>,
    pub selected: Option<Vec<usize>>,
    pub was_correct: Option<bool>,
    pub original_indices: Option<Vec<usize>>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct QuizDeckRecord {
    pub id: i64,
    pub title: String,
    pub total: i32,
    pub attempted: i32,
    pub correct: i32,
}

#[derive(Debug, Clone, Deserialize)]
pub struct SourceLine {
    pub text: String,
    #[serde(default)]
    pub red: bool,
}

fn option_prefix(text: &str) -> Option<(usize, &str)> {
    let text = text.trim_start();
    let bytes = text.as_bytes();
    if bytes.is_empty() || !bytes[0].is_ascii_alphabetic() {
        return None;
    }
    let index = bytes[0].to_ascii_uppercase().wrapping_sub(b'A') as usize;
    if index >= 8 {
        return None;
    }
    // Standalone single letters in Word lists: only 'a'/'b' can be an option marker.
    // Letters like 'g', 'h', 'n' are code variables or wrap remnants.
    if bytes.len() == 1 {
        if index <= 1 {
            return Some((index, ""));
        } else {
            return None;
        }
    }
    if !matches!(bytes[1], b'.' | b')' | b':' | b'-') {
        return None;
    }
    // Prevent snippets such as "e) {" or trailing single-letter punctuation from being treated as choices.
    if index >= 4 && bytes[1] != b'.' {
        return None;
    }
    let rest = text[2..].trim();
    if index >= 4 && rest.is_empty() {
        return None;
    }
    Some((index, rest))
}

fn question_header(text: &str) -> Option<&str> {
    let text = text.trim();
    let lower = text.to_lowercase();
    let prefix = if lower.starts_with("câu ") {
        5
    } else if lower.starts_with("question ") {
        9
    } else {
        0
    };
    if prefix > 0 {
        let tail = text.get(prefix..)?.trim_start();
        let digits = tail.bytes().take_while(u8::is_ascii_digit).count();
        if digits > 0 {
            return Some(tail[digits..].trim_start_matches(['.', ':', ')', '-', ' ']).trim());
        }
    }
    // Đối với câu không có tiền tố "Câu": chỉ nhận dạng nếu là "<số>. <chữ>" với số > 0 (ví dụ "491. Thuật toán...")
    // Tránh nhận nhầm số float C++ như "10.10f};" hay "12.0};"
    let digits = text.bytes().take_while(u8::is_ascii_digit).count();
    if digits > 0 && text.as_bytes().get(digits) == Some(&b'.') {
        if let Ok(num) = text[..digits].parse::<usize>() {
            if num > 0 {
                let has_space_after_dot = text.as_bytes().get(digits + 1).is_some_and(|&b| b == b' ' || b == b'\t');
                let remainder = text[digits + 1..].trim_start();
                let starts_with_letter = remainder.chars().next().is_some_and(char::is_alphabetic);
                if has_space_after_dot && starts_with_letter {
                    let clean = remainder.trim();
                    if !clean.is_empty() {
                        return Some(clean);
                    }
                }
            }
        }
    }
    None
}

fn explicit_answers(text: &str) -> Option<&str> {
    let lower = text.trim().to_lowercase();
    for marker in ["đáp án", "đ/a", "đ.a", "answer", "đúng"] {
        if lower.starts_with(marker) {
            // Slice original ASCII-safe suffix by the normalized marker byte length.
            let after = text.trim().get(marker.len()..)?.trim_start();
            if let Some(value) = after.strip_prefix(':').or_else(|| after.strip_prefix('：')) {
                return Some(value.trim());
            }
        }
    }
    None
}

fn letters_to_indices(text: &str, option_count: usize) -> Vec<usize> {
    let mut set = BTreeSet::new();
    for token in text.split(|c: char| !c.is_ascii_alphabetic()) {
        if token.len() == 1 {
            let index = (token.as_bytes()[0].to_ascii_uppercase() - b'A') as usize;
            if index < option_count {
                set.insert(index);
            }
        }
    }
    set.into_iter().collect()
}

fn save_question(
    questions: &mut Vec<QuizQuestion>,
    prompt: &mut String,
    options: &mut Vec<Option<String>>,
    correct: &mut BTreeSet<usize>,
    active_option: &mut Option<usize>,
) {
    let count = options
        .iter()
        .take_while(|item| item.as_ref().is_some_and(|s| !s.trim().is_empty()))
        .count();
    if !prompt.trim().is_empty() && count >= 2 {
        questions.push(QuizQuestion {
            prompt: prompt.trim().to_string(),
            options: options[..count]
                .iter()
                .map(|item| item.as_ref().expect("checked above").trim().to_string())
                .collect(),
            correct: correct.iter().copied().filter(|index| *index < count).collect(),
        });
    }
    prompt.clear();
    options.clear();
    correct.clear();
    *active_option = None;
}

fn is_standalone_page_number_or_footer(text: &str) -> bool {
    let t = text.trim();
    if t.is_empty() {
        return true;
    }
    if t.chars().all(|c| c.is_ascii_digit()) {
        return true;
    }
    let lower = t.to_lowercase();
    if lower.starts_with("trang") || lower.starts_with("page") {
        return true;
    }
    if (t.starts_with('-') && t.ends_with('-')) || (t.starts_with('[') && t.ends_with(']')) {
        let inner = t[1..t.len() - 1].trim();
        if inner.chars().all(|c| c.is_ascii_digit() || c == '/' || c == ' ') {
            return true;
        }
    }
    if let Some((l, r)) = t.split_once('/') {
        if l.trim().chars().all(|c| c.is_ascii_digit()) && r.trim().chars().all(|c| c.is_ascii_digit()) {
            return true;
        }
    }
    false
}

fn append_to_prompt(prompt: &mut String, text: &str) {
    if prompt.is_empty() {
        prompt.push_str(text);
        return;
    }
    if prompt.ends_with('-') && !prompt.ends_with(" -") && !prompt.ends_with("--") {
        prompt.pop();
        prompt.push_str(text);
        return;
    }
    let trimmed = prompt.trim_end();
    let ends_with_block = trimmed.ends_with(':')
        || trimmed.ends_with(';')
        || trimmed.ends_with('{')
        || trimmed.ends_with('}');

    let is_code_line = text.starts_with("#include")
        || text.starts_with("int ")
        || text.starts_with("float ")
        || text.starts_with("double ")
        || text.starts_with("char ")
        || text.starts_with("void ")
        || text.starts_with("struct ")
        || text.starts_with("for(")
        || text.starts_with("for ")
        || text.starts_with("while(")
        || text.starts_with("while ")
        || text.starts_with("if(")
        || text.starts_with("if ")
        || text.starts_with("return ")
        || text.starts_with("cout")
        || text.starts_with("cin")
        || text.starts_with("printf")
        || text.starts_with("scanf");

    if ends_with_block || is_code_line {
        prompt.push('\n');
    } else {
        prompt.push(' ');
    }
    prompt.push_str(text);
}

fn append_to_option(option: &mut String, text: &str) {
    if option.is_empty() {
        option.push_str(text);
        return;
    }
    let trimmed = option.trim_end();
    let is_code = trimmed.ends_with(';')
        || trimmed.ends_with('{')
        || trimmed.ends_with('}')
        || text.starts_with('{')
        || text.starts_with('}')
        || text.starts_with("for(")
        || text.starts_with("for ")
        || text.starts_with("while(")
        || text.starts_with("while ")
        || text.starts_with("if(")
        || text.starts_with("if ")
        || text.starts_with("return ")
        || text.starts_with("int ")
        || text.starts_with("float ")
        || text.starts_with("double ")
        || text.starts_with("bool ");

    if is_code {
        option.push('\n');
    } else {
        option.push(' ');
    }
    option.push_str(text);
}

fn split_inline_source_line(text: &str) -> impl Iterator<Item = &str> {
    let text = text.trim();
    let cuts = text.char_indices().filter_map(|(index, ch)| {
        if index == 0 || !matches!(ch.to_ascii_uppercase(), 'A'..='H') {
            return None;
        }
        let tail = text.get(index + 1..)?.strip_prefix('.')?;
        tail.chars().next().is_none_or(char::is_whitespace).then_some(index)
    });
    let mut start = 0;
    cuts.chain(std::iter::once(text.len())).map(move |end| {
        let value = text[start..end].trim();
        start = end;
        value
    }).filter(|value| !value.is_empty())
}

/// Core question parser from parsed source lines with red formatting metadata.
pub fn parse_source_lines(lines: &[SourceLine]) -> Result<Vec<QuizQuestion>, String> {
    parse_source(lines.iter().map(|line| Ok((Cow::Borrowed(line.text.as_str()), line.red))))
}

fn parse_source<'a>(
    lines: impl IntoIterator<Item = Result<(Cow<'a, str>, bool), String>>,
) -> Result<Vec<QuizQuestion>, String> {
    let mut questions = Vec::new();
    let mut prompt = String::new();
    let mut options: Vec<Option<String>> = Vec::new();
    let mut correct = BTreeSet::new();
    let mut active_option = None;

    for (index, line) in lines.into_iter().enumerate() {
        if index >= 100_000 {
            return Err("Tệp quá nhiều dòng".into());
        }
        let (line, red) = line?;
        for text in split_inline_source_line(&line) {
            if let Some(header) = question_header(text) {
                save_question(
                    &mut questions,
                    &mut prompt,
                    &mut options,
                    &mut correct,
                    &mut active_option,
                );
                prompt.push_str(header);
                continue;
            }
            if let Some(answer) = explicit_answers(text) {
                correct.extend(letters_to_indices(answer, options.len()));
                continue;
            }
            if let Some((index, content)) = option_prefix(text) {
                if !prompt.is_empty() && index < 8 {
                    let has_any_option = options.iter().any(Option::is_some);
                    let valid_start = if !has_any_option {
                        index <= 1
                    } else {
                        let max_existing = options.iter().rposition(Option::is_some).unwrap_or(0);
                        index <= max_existing + 2
                    };

                    if valid_start {
                        // Bare letters can also be code variables. Treat them as an
                        // answer label only when there is no active answer yet.
                        let bare_letter = text.len() == 1;
                        if !(bare_letter && active_option.is_some()) {
                            if options.len() <= index {
                                options.resize(index + 1, None);
                            }
                            if options[index].is_none() {
                                options[index] = Some(content.to_string());
                                active_option = Some(index);
                                if red {
                                    correct.insert(index);
                                }
                                continue;
                            }
                        }
                    }
                }
            }

            // Filter out page numbers or header/footer noise, BUT do not drop answer numbers when an option is waiting for content
            let active_option_empty = active_option
                .and_then(|idx| options.get(idx))
                .and_then(|opt| opt.as_ref())
                .is_some_and(|s| s.trim().is_empty());

            if !prompt.is_empty() && !active_option_empty && is_standalone_page_number_or_footer(text) {
                continue;
            }

            if let Some(index) = active_option {
                if let Some(Some(option)) = options.get_mut(index) {
                    append_to_option(option, text);
                    if red {
                        correct.insert(index);
                    }
                }
            } else {
                append_to_prompt(&mut prompt, text);
            }
        }
    }
    save_question(
        &mut questions,
        &mut prompt,
        &mut options,
        &mut correct,
        &mut active_option,
    );
    Ok(questions)
}

/// Parse normal/standalone/multiline answer labels, including source documents
/// that list B before A. Keep multiline C++ snippets intact instead of
/// silently discarding the entire question.
pub fn parse_lines(input: &str) -> Result<String, String> {
    let lines: Vec<SourceLine> = serde_json::from_str(input).map_err(|e| e.to_string())?;
    let questions = parse_source_lines(&lines)?;
    serde_json::to_string(&questions).map_err(|e| e.to_string())
}

fn answer_values(value: &Value, count: usize) -> Vec<usize> {
    let mut set = BTreeSet::new();
    let values: Vec<&Value> = match value {
        Value::Array(items) => items.iter().collect(),
        _ => vec![value],
    };
    for answer in values {
        if let Some(n) = answer.as_u64() {
            if (n as usize) < count {
                set.insert(n as usize); // integer answer indexes are 0-based
            }
        } else if let Some(s) = answer.as_str() {
            set.extend(letters_to_indices(s, count));
        }
    }
    set.into_iter().collect()
}

pub fn parse_json_questions(input: &str) -> Result<Vec<QuizQuestion>, String> {
    let data: Value = serde_json::from_str(input).map_err(|e| e.to_string())?;
    let questions = data
        .as_array()
        .or_else(|| data.get("questions").and_then(Value::as_array))
        .ok_or_else(|| "JSON phải là danh sách câu hỏi hoặc chứa 'questions'".to_string())?;
    if questions.len() > 10_000 {
        return Err("Tệp quá nhiều câu hỏi".into());
    }
    let mut result = Vec::new();
    for item in questions {
        let prompt = ["prompt", "question", "text", "title"]
            .iter()
            .find_map(|key| item.get(key).and_then(Value::as_str))
            .unwrap_or("")
            .trim();
        let choices = item
            .get("options")
            .or_else(|| item.get("choices"))
            .and_then(Value::as_array);
        let Some(choices) = choices else { continue };
        let options: Vec<String> = choices
            .iter()
            .map(|option| {
                option
                    .as_str()
                    .or_else(|| option.get("text").and_then(Value::as_str))
                    .unwrap_or("")
                    .trim()
                    .to_string()
            })
            .collect();
        if prompt.is_empty()
            || !(2..=8).contains(&options.len())
            || options.iter().any(String::is_empty)
        {
            continue;
        }
        let mut correct = BTreeSet::new();
        for (index, option) in choices.iter().enumerate() {
            if option.get("correct").and_then(Value::as_bool) == Some(true) {
                correct.insert(index);
            }
        }
        for key in [
            "correct",
            "correct_indices",
            "correctIndices",
            "answers",
            "answer",
            "correctAnswer",
        ] {
            if let Some(answer) = item.get(key) {
                correct.extend(answer_values(answer, options.len()));
            }
        }
        result.push(QuizQuestion {
            prompt: prompt.into(),
            options,
            correct: correct.into_iter().collect(),
        });
    }
    Ok(result)
}

pub fn parse_json(input: &str) -> Result<String, String> {
    let result = parse_json_questions(input)?;
    serde_json::to_string(&result).map_err(|e| e.to_string())
}

// ---------------------------------------------------------------------------
// DOCX ZIP Extraction & XML Parsing
// ---------------------------------------------------------------------------

const MAX_DOC_XML: usize = 20 * 1024 * 1024;

fn decompress_entry(
    compressed: &[u8],
    comp_method: u16,
    _uncomp_size: usize,
) -> Result<Vec<u8>, String> {
    match comp_method {
        0 => {
            if compressed.len() > MAX_DOC_XML {
                return Err("word/document.xml vượt quá giới hạn 20MB".into());
            }
            Ok(compressed.to_vec())
        }
        8 => {
            miniz_oxide::inflate::decompress_to_vec_with_limit(compressed, MAX_DOC_XML)
                .map_err(|error| match error.status {
                    miniz_oxide::inflate::TINFLStatus::HasMoreOutput =>
                        "word/document.xml sau giải nén vượt quá 20MB".into(),
                    _ => "Lỗi giải nén document.xml".into(),
                })
        }
        other => Err(format!("Phương thức nén zip không hỗ trợ: {other}")),
    }
}

fn read_local_zip_entry(
    zip_bytes: &[u8],
    local_offset: usize,
    comp_method: u16,
    comp_size: usize,
    uncomp_size: usize,
) -> Result<Vec<u8>, String> {
    if zip_bytes.len() < 30 || local_offset > zip_bytes.len() - 30 || &zip_bytes[local_offset..local_offset + 4] != b"PK\x03\x04" {
        return Err("Tiêu đề local zip không hợp lệ".into());
    }
    let name_len = u16::from_le_bytes([zip_bytes[local_offset + 26], zip_bytes[local_offset + 27]]) as usize;
    let extra_len = u16::from_le_bytes([zip_bytes[local_offset + 28], zip_bytes[local_offset + 29]]) as usize;
    let data_start = local_offset + 30 + name_len + extra_len;
    if data_start > zip_bytes.len() || comp_size > zip_bytes.len() - data_start {
        return Err("Dữ liệu tệp zip bị cắt ngắn".into());
    }
    let compressed_data = &zip_bytes[data_start..data_start + comp_size];
    decompress_entry(compressed_data, comp_method, uncomp_size)
}

fn scan_local_zip_headers(zip_bytes: &[u8]) -> Result<Vec<u8>, String> {
    let mut i = 0;
    let mut entries = 0;
    while i + 30 <= zip_bytes.len() {
        if &zip_bytes[i..i + 4] == b"PK\x03\x04" {
            entries += 1;
            if entries > MAX_DOCX_ZIP_ENTRIES {
                return Err("DOCX có quá nhiều mục ZIP".into());
            }
            let comp_method = u16::from_le_bytes([zip_bytes[i + 8], zip_bytes[i + 9]]);
            let comp_size = u32::from_le_bytes([
                zip_bytes[i + 18],
                zip_bytes[i + 19],
                zip_bytes[i + 20],
                zip_bytes[i + 21],
            ]) as usize;
            let uncomp_size = u32::from_le_bytes([
                zip_bytes[i + 22],
                zip_bytes[i + 23],
                zip_bytes[i + 24],
                zip_bytes[i + 25],
            ]) as usize;
            let name_len = u16::from_le_bytes([zip_bytes[i + 26], zip_bytes[i + 27]]) as usize;
            let extra_len = u16::from_le_bytes([zip_bytes[i + 28], zip_bytes[i + 29]]) as usize;
            let name_start = i + 30;
            if name_start + name_len <= zip_bytes.len() {
                let name = &zip_bytes[name_start..name_start + name_len];
                if name == b"word/document.xml" {
                    let data_start = name_start + name_len + extra_len;
                    if data_start <= zip_bytes.len() && comp_size > 0 && comp_size <= zip_bytes.len() - data_start {
                        let data = &zip_bytes[data_start..data_start + comp_size];
                        return decompress_entry(data, comp_method, uncomp_size);
                    }
                }
            }
            let data_start = name_start + name_len + extra_len;
            i = data_start.saturating_add(comp_size).min(zip_bytes.len());
        } else {
            i += 1;
        }
    }
    Err("Không tìm thấy word/document.xml trong DOCX".into())
}

const MAX_DOCX_ZIP_ENTRIES: usize = 32_768;

pub fn extract_docx_xml(zip_bytes: &[u8]) -> Result<Vec<u8>, String> {
    if zip_bytes.len() < 22 {
        return Err("Tệp quá nhỏ hoặc không phải DOCX hợp lệ".into());
    }

    // Try finding Central Directory End record (PK\x05\x06) from end
    let max_search = zip_bytes.len().min(65536 + 22);
    let search_start = zip_bytes.len() - max_search;
    let mut eocd_offset = None;
    for i in (search_start..=zip_bytes.len() - 22).rev() {
        if &zip_bytes[i..i + 4] == b"PK\x05\x06" {
            eocd_offset = Some(i);
            break;
        }
    }

    if let Some(pos) = eocd_offset {
        let total_entries =
            u16::from_le_bytes([zip_bytes[pos + 10], zip_bytes[pos + 11]]) as usize;
        let cd_size = u32::from_le_bytes([
            zip_bytes[pos + 12],
            zip_bytes[pos + 13],
            zip_bytes[pos + 14],
            zip_bytes[pos + 15],
        ]) as usize;
        let cd_offset = u32::from_le_bytes([
            zip_bytes[pos + 16],
            zip_bytes[pos + 17],
            zip_bytes[pos + 18],
            zip_bytes[pos + 19],
        ]) as usize;

        if total_entries > MAX_DOCX_ZIP_ENTRIES {
            return Err("DOCX có quá nhiều mục ZIP".into());
        }
        if cd_offset <= zip_bytes.len() && cd_size <= zip_bytes.len() - cd_offset {
            let mut curr = cd_offset;
            for _ in 0..total_entries {
                if curr + 46 > zip_bytes.len() || &zip_bytes[curr..curr + 4] != b"PK\x01\x02" {
                    break;
                }
                let comp_method =
                    u16::from_le_bytes([zip_bytes[curr + 10], zip_bytes[curr + 11]]);
                let comp_size = u32::from_le_bytes([
                    zip_bytes[curr + 20],
                    zip_bytes[curr + 21],
                    zip_bytes[curr + 22],
                    zip_bytes[curr + 23],
                ]) as usize;
                let uncomp_size = u32::from_le_bytes([
                    zip_bytes[curr + 24],
                    zip_bytes[curr + 25],
                    zip_bytes[curr + 26],
                    zip_bytes[curr + 27],
                ]) as usize;
                let name_len =
                    u16::from_le_bytes([zip_bytes[curr + 28], zip_bytes[curr + 29]]) as usize;
                let extra_len =
                    u16::from_le_bytes([zip_bytes[curr + 30], zip_bytes[curr + 31]]) as usize;
                let comment_len =
                    u16::from_le_bytes([zip_bytes[curr + 32], zip_bytes[curr + 33]]) as usize;
                let local_offset = u32::from_le_bytes([
                    zip_bytes[curr + 42],
                    zip_bytes[curr + 43],
                    zip_bytes[curr + 44],
                    zip_bytes[curr + 45],
                ]) as usize;

                let name_start = curr + 46;
                if name_start + name_len <= zip_bytes.len() {
                    let name = &zip_bytes[name_start..name_start + name_len];
                    if name == b"word/document.xml" {
                        return read_local_zip_entry(
                            zip_bytes,
                            local_offset,
                            comp_method,
                            comp_size,
                            uncomp_size,
                        );
                    }
                }
                curr += 46 + name_len + extra_len + comment_len;
            }
        }
    }

    scan_local_zip_headers(zip_bytes)
}

fn is_red(hex: &str) -> bool {
    let hex = hex.trim().trim_start_matches('#');
    if hex.len() != 6 {
        return false;
    }
    let Ok(code) = u32::from_str_radix(hex, 16) else {
        return false;
    };
    let r = (code >> 16) & 255;
    let g = (code >> 8) & 255;
    let b = code & 255;
    r >= 130 && (r as f64) >= (g as f64) * 1.6 && (r as f64) >= (b as f64) * 1.6
}

#[derive(Debug, Clone, Copy)]
struct ColoredRange {
    start: usize,
    end_exclusive: usize,
}

fn add_docx_paragraph(
    output: &mut Vec<SourceLine>,
    original: &str,
    red_runs: &[ColoredRange],
    numbered: bool,
) {
    if original.trim().is_empty() {
        return;
    }
    let prefix = if numbered { "a. " } else { "" };
    let prefix_len = prefix.chars().count();
    let text = format!("{prefix}{original}");
    let chars: Vec<char> = text.chars().collect();
    let text_len = chars.len();

    // Cuts at inline option labels [a-dA-D]\.(?=[\s\u00A0]|$)
    let mut cuts = vec![0];
    for i in 0..text_len {
        let c = chars[i];
        if c.is_ascii_alphabetic() {
            let upper = c.to_ascii_uppercase();
            if ('A'..='D').contains(&upper) && i + 1 < text_len && chars[i + 1] == '.' {
                let is_end_or_space = if i + 2 < text_len {
                    chars[i + 2].is_whitespace() || chars[i + 2] == '\u{00a0}'
                } else {
                    true
                };
                if is_end_or_space {
                    cuts.push(i);
                }
            }
        }
    }
    cuts.push(text_len);
    cuts.sort_unstable();
    cuts.dedup();

    for w in cuts.windows(2) {
        let start = w[0];
        let end = w[1];
        let chunk: String = chars[start..end].iter().collect();
        let content = chunk.trim();
        if content.is_empty() {
            continue;
        }
        let is_marked_red = red_runs.iter().any(|range| {
            range.start + prefix_len < end && range.end_exclusive + prefix_len > start
        });
        output.push(SourceLine {
            text: content.to_string(),
            red: is_marked_red,
        });
    }
}

fn get_attribute_value<'a>(tag_content: &'a str, attr_name: &str) -> Option<&'a str> {
    let mut search = 0;
    while let Some(pos) = tag_content[search..].find(attr_name) {
        let abs_pos = search + pos;
        let before_ok = abs_pos == 0
            || tag_content.as_bytes()[abs_pos - 1].is_ascii_whitespace()
            || tag_content.as_bytes()[abs_pos - 1] == b':';
        let after = &tag_content[abs_pos + attr_name.len()..];
        let after_trimmed = after.trim_start();
        if before_ok && after_trimmed.starts_with('=') {
            let rest = after_trimmed[1..].trim_start();
            if let Some(quote) = rest.chars().next() {
                if quote == '"' || quote == '\'' {
                    let val_start = &rest[quote.len_utf8()..];
                    if let Some(end_quote) = val_start.find(quote) {
                        return Some(&val_start[..end_quote]);
                    }
                }
            }
        }
        search = abs_pos + attr_name.len();
    }
    None
}

fn unescape_xml(input: &str) -> String {
    if !input.contains('&') {
        return input.to_string();
    }
    let mut out = String::with_capacity(input.len());
    let bytes = input.as_bytes();
    let len = bytes.len();
    let mut last = 0;
    let mut i = 0;
    while i < len {
        if bytes[i] == b'&' {
            let limit = (i + 11).min(len);
            if let Some(pos) = bytes[i + 1..limit].iter().position(|&b| b == b';') {
                let entity_end = i + 1 + pos;
                let entity = &input[i + 1..entity_end];
                let decoded = match entity {
                    "lt" => Some('<'),
                    "gt" => Some('>'),
                    "amp" => Some('&'),
                    "quot" => Some('"'),
                    "apos" => Some('\''),
                    "nbsp" => Some('\u{00a0}'),
                    s if s.starts_with("#x") || s.starts_with("#X") => {
                        u32::from_str_radix(&s[2..], 16).ok().and_then(char::from_u32)
                    }
                    s if s.starts_with('#') => {
                        s[1..].parse::<u32>().ok().and_then(char::from_u32)
                    }
                    _ => None,
                };
                if let Some(ch) = decoded {
                    out.push_str(&input[last..i]);
                    out.push(ch);
                    i = entity_end + 1;
                    last = i;
                    continue;
                }
            }
            i += 1;
        } else {
            i += 1;
        }
    }
    if last < len {
        out.push_str(&input[last..]);
    }
    out
}

pub fn parse_docx_xml(xml: &[u8]) -> Result<Vec<SourceLine>, String> {
    let xml_str = std::str::from_utf8(xml).map_err(|e| format!("Invalid UTF-8 in XML: {e}"))?;
    let mut result = Vec::new();
    let mut paragraph = String::new();
    let mut red_runs = Vec::new();
    let mut numbered = false;
    let mut run_red = false;
    let mut in_text_node = false;

    let mut i = 0;
    let bytes = xml_str.as_bytes();
    let len = bytes.len();

    while i < len {
        if bytes[i] == b'<' {
            if let Some(close_rel) = bytes[i..].iter().position(|&b| b == b'>') {
                let tag_end = i + close_rel;
                let tag_inner = xml_str[i + 1..tag_end].trim();
                let is_closing = tag_inner.starts_with('/');
                let is_self_closing = tag_inner.ends_with('/');
                let tag_body = if is_closing {
                    tag_inner[1..].trim_start()
                } else if is_self_closing {
                    tag_inner[..tag_inner.len() - 1].trim_end()
                } else {
                    tag_inner
                };

                let name = tag_body.split_whitespace().next().unwrap_or("");
                let local_name = name.split(':').next_back().unwrap_or(name);

                if is_closing {
                    match local_name {
                        "p" => {
                            add_docx_paragraph(&mut result, &paragraph, &red_runs, numbered);
                            paragraph.clear();
                            red_runs.clear();
                            numbered = false;
                        }
                        "t" => {
                            in_text_node = false;
                        }
                        _ => {}
                    }
                } else {
                    match local_name {
                        "p" => {
                            paragraph.clear();
                            red_runs.clear();
                            numbered = false;
                        }
                        "numPr" => {
                            numbered = true;
                        }
                        "r" => {
                            run_red = false;
                        }
                        "color" => {
                            if let Some(val) = get_attribute_value(tag_body, "val") {
                                if is_red(val) {
                                    run_red = true;
                                }
                            }
                        }
                        "t" => {
                            in_text_node = true;
                        }
                        "tab" => {
                            paragraph.push(' ');
                        }
                        "br" => {
                            paragraph.push('\n');
                        }
                        _ => {}
                    }
                    if is_self_closing && local_name == "p" {
                        add_docx_paragraph(&mut result, &paragraph, &red_runs, numbered);
                        paragraph.clear();
                        red_runs.clear();
                        numbered = false;
                    }
                }
                i = tag_end + 1;
            } else {
                break;
            }
        } else {
            let text_start = i;
            let next_tag = bytes[i..].iter().position(|&b| b == b'<').unwrap_or(len - i);
            let text_chunk = &xml_str[text_start..text_start + next_tag];
            if in_text_node && !text_chunk.is_empty() {
                let unescaped = unescape_xml(text_chunk);
                let start_char = paragraph.chars().count();
                paragraph.push_str(&unescaped);
                let end_char = paragraph.chars().count();
                if run_red && end_char > start_char {
                    red_runs.push(ColoredRange {
                        start: start_char,
                        end_exclusive: end_char,
                    });
                }
            }
            i = text_start + next_tag;
        }
    }
    Ok(result)
}

pub fn parse_docx_bytes(bytes: &[u8]) -> Result<Vec<QuizQuestion>, String> {
    let xml = extract_docx_xml(bytes)?;
    let lines = parse_docx_xml(&xml)?;
    parse_source_lines(&lines)
}

pub fn extract_pdf_text(pdf_bytes: &[u8]) -> Result<String, String> {
    let lines = crate::pdf_extract::extract_source_lines_from_mem(pdf_bytes)
        .map_err(|e| format!("Không thể đọc tệp PDF: {e}"))?;
    Ok(lines.into_iter().map(|l| l.text).collect::<Vec<_>>().join("\n"))
}

fn plain_quiz_line(line: &str) -> bool {
    let text = line.trim();
    !text.is_empty() && !text.eq_ignore_ascii_case("chỉnh sửa bằng wps office")
}

pub fn parse_plain_text(text: &str) -> Result<Vec<QuizQuestion>, String> {
    parse_source(text.lines().filter(|line| plain_quiz_line(line))
        .map(|line| Ok((Cow::Borrowed(line), false))))
}

pub fn import_quiz(
    file_bytes: &[u8],
    file_ext: &str,
    default_title: &str,
) -> Result<(String, Vec<QuizQuestion>, String), String> {
    let questions = match file_ext.to_lowercase().as_str() {
        "docx" => parse_docx_bytes(file_bytes)?,
        "pdf" => {
            pdf_questions(crate::pdf_extract::extract_source_lines_from_mem(file_bytes))?
        }
        "json" => {
            let s = std::str::from_utf8(file_bytes)
                .map_err(|e| e.to_string())?
                .trim_start_matches('\u{feff}');
            parse_json_questions(s)?
        }
        "txt" => {
            let s = std::str::from_utf8(file_bytes)
                .map_err(|e| e.to_string())?
                .trim_start_matches('\u{feff}');
            parse_plain_text(s)?
        }
        other => return Err(format!("Định dạng tệp không được hỗ trợ: {other}")),
    };

    describe_import(questions, file_ext, default_title)
}

fn pdf_questions(
    lines: Result<Vec<SourceLine>, crate::pdf_extract::OutputError>,
) -> Result<Vec<QuizQuestion>, String> {
    let lines = lines.map_err(|e| format!("Không thể đọc tệp PDF: {e}"))?;
    if lines.is_empty() {
        return Err("PDF không có lớp văn bản. Bản scan cần OCR và chưa được hỗ trợ.".into());
    }
    parse_source_lines(&lines)
}

fn describe_import(
    questions: Vec<QuizQuestion>, file_ext: &str, default_title: &str,
) -> Result<(String, Vec<QuizQuestion>, String), String> {
    if questions.is_empty() {
        return Err(
            "Không tìm thấy câu hỏi hợp lệ. Kiểm tra định dạng 'Câu 1:', 'A.', 'B.' và nội dung tệp."
                .into(),
        );
    }

    let missing = questions.iter().filter(|q| q.correct.is_empty()).count();
    let multiple = questions.iter().filter(|q| q.correct.len() > 1).count();
    let mut note = format!("Đã nhận {} câu. ", questions.len());
    if missing > 0 {
        use std::fmt::Write as _;
        let _ = write!(note, "{missing} câu chưa có đáp án, hãy chọn trước khi lưu. ");
    }
    if multiple > 0 {
        use std::fmt::Write as _;
        let _ = write!(note, "{multiple} câu có nhiều đáp án được đánh dấu, nên kiểm tra lại. ");
    }
    if file_ext.eq_ignore_ascii_case("pdf") {
        note.push_str("PDF chỉ đọc lớp chữ; chưa tự xác định màu đỏ.");
    }
    let title = default_title.trim();
    let title = if title.is_empty() { "Bộ đề mới" } else { title };
    Ok((title.to_string(), questions, note.trim().to_string()))
}

// ---------------------------------------------------------------------------
// Binary Wire Protocol (TKB1Q & TKB1D)
// ---------------------------------------------------------------------------

pub fn encode_quiz_questions_wire(
    notice: &str,
    questions: &[QuizQuestionRecord],
) -> Result<Vec<u8>, String> {
    let mut out = binary_header(b'Q');
    binary_str(&mut out, notice)?;
    binary_count(&mut out, questions.len())?;
    for q in questions {
        binary_i64(&mut out, q.id);
        binary_str(&mut out, &q.prompt)?;
        binary_count(&mut out, q.options.len())?;
        for opt in &q.options {
            binary_str(&mut out, opt)?;
        }
        binary_count(&mut out, q.correct.len())?;
        for &idx in &q.correct {
            binary_i32(&mut out, idx as i32);
        }
        if let Some(sel) = &q.selected {
            binary_count(&mut out, sel.len())?;
            for &idx in sel {
                binary_i32(&mut out, idx as i32);
            }
        } else {
            binary_i32(&mut out, -1);
        }
        let was_correct_byte = match q.was_correct {
            Some(true) => 1i8,
            Some(false) => 0i8,
            None => -1i8,
        };
        out.push(was_correct_byte as u8);
        if let Some(orig) = &q.original_indices {
            binary_count(&mut out, orig.len())?;
            for &idx in orig {
                binary_i32(&mut out, idx as i32);
            }
        } else {
            binary_i32(&mut out, -1);
        }
    }
    Ok(out)
}

pub fn encode_decks_wire(decks: &[QuizDeckRecord]) -> Result<Vec<u8>, String> {
    let mut out = binary_header(b'D');
    binary_count(&mut out, decks.len())?;
    for d in decks {
        binary_i64(&mut out, d.id);
        binary_str(&mut out, &d.title)?;
        binary_i32(&mut out, d.total);
        binary_i32(&mut out, d.attempted);
        binary_i32(&mut out, d.correct);
    }
    Ok(out)
}

fn read_wire_i32(bytes: &[u8], offset: &mut usize) -> Result<i32, String> {
    if *offset + 4 > bytes.len() {
        return Err("Hết dữ liệu khi đọc i32".into());
    }
    let val = i32::from_be_bytes([
        bytes[*offset],
        bytes[*offset + 1],
        bytes[*offset + 2],
        bytes[*offset + 3],
    ]);
    *offset += 4;
    Ok(val)
}

fn read_wire_i64(bytes: &[u8], offset: &mut usize) -> Result<i64, String> {
    if *offset + 8 > bytes.len() {
        return Err("Hết dữ liệu khi đọc i64".into());
    }
    let val = i64::from_be_bytes([
        bytes[*offset],
        bytes[*offset + 1],
        bytes[*offset + 2],
        bytes[*offset + 3],
        bytes[*offset + 4],
        bytes[*offset + 5],
        bytes[*offset + 6],
        bytes[*offset + 7],
    ]);
    *offset += 8;
    Ok(val)
}

fn read_wire_str(bytes: &[u8], offset: &mut usize) -> Result<String, String> {
    let len = read_wire_i32(bytes, offset)? as usize;
    if len > 8 * 1024 * 1024 || *offset + len > bytes.len() {
        return Err("Độ dài chuỗi nhị phân không hợp lệ".into());
    }
    let s = std::str::from_utf8(&bytes[*offset..*offset + len])
        .map_err(|e| e.to_string())?
        .to_string();
    *offset += len;
    Ok(s)
}

pub fn decode_quiz_questions_wire(bytes: &[u8]) -> Result<Vec<QuizQuestion>, String> {
    if bytes.len() < 5 || &bytes[0..5] != b"TKB1Q" {
        return Err("Chữ ký nhị phân không khớp: kỳ vọng TKB1Q".into());
    }
    let mut offset = 5;
    let _notice = read_wire_str(bytes, &mut offset)?;
    let count = read_wire_i32(bytes, &mut offset)? as usize;
    if count > 100_000 {
        return Err("Số lượng câu hỏi trong nhị phân quá lớn".into());
    }
    let mut questions = Vec::with_capacity(count);
    for _ in 0..count {
        let _id = read_wire_i64(bytes, &mut offset)?;
        let prompt = read_wire_str(bytes, &mut offset)?;
        let opt_count = read_wire_i32(bytes, &mut offset)? as usize;
        if opt_count > 20 {
            return Err("Số lựa chọn cho một câu hỏi vượt giới hạn".into());
        }
        let mut options = Vec::with_capacity(opt_count);
        for _ in 0..opt_count {
            options.push(read_wire_str(bytes, &mut offset)?);
        }
        let cor_count = read_wire_i32(bytes, &mut offset)? as usize;
        let mut correct = Vec::with_capacity(cor_count);
        for _ in 0..cor_count {
            let idx = read_wire_i32(bytes, &mut offset)?;
            if idx >= 0 {
                correct.push(idx as usize);
            }
        }
        let sel_count = read_wire_i32(bytes, &mut offset)?;
        if sel_count > 0 {
            for _ in 0..sel_count {
                let _ = read_wire_i32(bytes, &mut offset)?;
            }
        }
        if offset < bytes.len() {
            offset += 1; // was_correct byte
        }
        if offset < bytes.len() {
            let orig_count = read_wire_i32(bytes, &mut offset)?;
            if orig_count > 0 {
                for _ in 0..orig_count {
                    let _ = read_wire_i32(bytes, &mut offset)?;
                }
            }
        }
        questions.push(QuizQuestion {
            prompt,
            options,
            correct,
        });
    }
    Ok(questions)
}

// ---------------------------------------------------------------------------
// Rusqlite Database Storage (quiz.db)
// ---------------------------------------------------------------------------

pub struct QuizDatabase {
    conn: Connection,
}

const QUIZ_SCHEMA: &str = "CREATE TABLE IF NOT EXISTS quiz_decks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                created_ms INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS quiz_questions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                deck_id INTEGER NOT NULL REFERENCES quiz_decks(id) ON DELETE CASCADE,
                position INTEGER NOT NULL,
                prompt TEXT NOT NULL,
                options_json TEXT NOT NULL,
                correct_json TEXT NOT NULL
            );
            CREATE INDEX IF NOT EXISTS idx_quiz_deck_order ON quiz_questions(deck_id, position);
            CREATE TABLE IF NOT EXISTS quiz_progress (
                question_id INTEGER PRIMARY KEY REFERENCES quiz_questions(id) ON DELETE CASCADE,
                selected_json TEXT NOT NULL,
                is_correct INTEGER NOT NULL,
                updated_ms INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS quiz_question_flags (
                question_id INTEGER PRIMARY KEY REFERENCES quiz_questions(id) ON DELETE CASCADE,
                flags INTEGER NOT NULL CHECK(flags BETWEEN 1 AND 3)
            );";

impl QuizDatabase {
    pub fn open(path: impl AsRef<Path>) -> SqlResult<Self> {
        let conn = Connection::open(path)?;
        conn.busy_timeout(Duration::from_secs(5))?;
        conn.pragma_update(None, "foreign_keys", "ON")?;
        conn.pragma_update(None, "journal_mode", "WAL")?;
        conn.execute_batch(QUIZ_SCHEMA)?;
        Ok(Self { conn })
    }

    pub fn in_memory() -> SqlResult<Self> {
        let conn = Connection::open_in_memory()?;
        conn.pragma_update(None, "foreign_keys", "ON")?;
        conn.execute_batch(QUIZ_SCHEMA)?;
        Ok(Self { conn })
    }

    pub fn list_decks(&self) -> SqlResult<Vec<QuizDeckRecord>> {
        let mut stmt = self.conn.prepare(
            "SELECT d.id, d.title, COUNT(q.id),
                COUNT(p.question_id), COALESCE(SUM(p.is_correct), 0)
                FROM quiz_decks d
                LEFT JOIN quiz_questions q ON q.deck_id=d.id
                LEFT JOIN quiz_progress p ON p.question_id=q.id
                GROUP BY d.id ORDER BY d.created_ms DESC, d.id DESC",
        )?;
        let rows = stmt.query_map([], |row| {
            Ok(QuizDeckRecord {
                id: row.get(0)?,
                title: row.get(1)?,
                total: row.get(2)?,
                attempted: row.get(3)?,
                correct: row.get(4)?,
            })
        })?;
        let mut decks = Vec::new();
        for r in rows {
            decks.push(r?);
        }
        Ok(decks)
    }

    pub fn load_questions(
        &self,
        deck_id: i64,
        wrong_only: bool,
    ) -> SqlResult<Vec<QuizQuestionRecord>> {
        let sql = if wrong_only {
            "SELECT q.id, q.prompt, q.options_json, q.correct_json,
                p.selected_json, p.is_correct
                FROM quiz_questions q
                LEFT JOIN quiz_progress p ON p.question_id=q.id
                WHERE q.deck_id=? AND p.is_correct=0 ORDER BY q.position ASC"
        } else {
            "SELECT q.id, q.prompt, q.options_json, q.correct_json,
                p.selected_json, p.is_correct
                FROM quiz_questions q
                LEFT JOIN quiz_progress p ON p.question_id=q.id
                WHERE q.deck_id=? ORDER BY q.position ASC"
        };
        let mut stmt = self.conn.prepare_cached(sql)?;
        let questions = stmt.query_map([deck_id], read_quiz_question)?.collect();
        questions
    }

    fn practice_order(&self, deck: i64, mode: i32) -> SqlResult<Vec<(i64, i8)>> {
        if !(0..=4).contains(&mode) {
            return Err(rusqlite::Error::InvalidQuery);
        }
        let mut stmt = self.conn.prepare_cached(
            "SELECT q.id, COALESCE(p.is_correct, -1)
             FROM quiz_questions q LEFT JOIN quiz_progress p ON p.question_id=q.id
             LEFT JOIN quiz_question_flags f ON f.question_id=q.id
             WHERE q.deck_id=?1 AND
                (?2 IN (0,4) OR (?2=1 AND p.is_correct=0)
                OR (?2=2 AND f.flags & 1 != 0) OR (?2=3 AND f.flags & 2 != 0))
             ORDER BY q.position",
        )?;
        let order = stmt.query_map(params![deck, mode], |row| Ok((row.get(0)?, row.get(1)?)))?.collect();
        order
    }

    fn question_flags(&mut self, id: i64, flag: i32) -> SqlResult<i32> {
        if ![0, 1, 2].contains(&flag) {
            return Err(rusqlite::Error::InvalidQuery);
        }
        let tx = self.conn.transaction_with_behavior(rusqlite::TransactionBehavior::Immediate)?;
        let old: i32 = tx.query_row(
            "SELECT COALESCE(f.flags, 0) FROM quiz_questions q
             LEFT JOIN quiz_question_flags f ON q.id=f.question_id WHERE q.id=?1",
            [id], |row| row.get(0),
        )?;
        let new = old ^ flag;
        if flag != 0 {
            if new == 0 {
                tx.execute("DELETE FROM quiz_question_flags WHERE question_id=?1", [id])?;
            } else {
                tx.execute(
                    "INSERT INTO quiz_question_flags(question_id, flags) VALUES (?1, ?2)
                     ON CONFLICT(question_id) DO UPDATE SET flags=excluded.flags",
                    params![id, new],
                )?;
            }
        }
        tx.commit()?;
        Ok(new)
    }

    fn practice_page(&self, ids: &[i64]) -> SqlResult<Vec<QuizQuestionRecord>> {
        let placeholders = vec!["?"; ids.len()].join(",");
        let sql = format!(
            "SELECT q.id, q.prompt, q.options_json, q.correct_json, p.selected_json, p.is_correct
             FROM quiz_questions q LEFT JOIN quiz_progress p ON p.question_id=q.id
             WHERE q.id IN ({placeholders})",
        );
        let mut stmt = self.conn.prepare_cached(&sql)?;
        let rows = stmt.query_map(rusqlite::params_from_iter(ids), read_quiz_question)?;
        let mut questions = HashMap::with_capacity(ids.len());
        for row in rows {
            let question = row?;
            questions.insert(question.id, question);
        }
        ids.iter().map(|id| questions.remove(id).ok_or(rusqlite::Error::QueryReturnedNoRows)).collect()
    }

    pub fn save_deck(&mut self, title: &str, questions: &[QuizQuestion]) -> SqlResult<i64> {
        if questions.is_empty() {
            return Err(rusqlite::Error::QueryReturnedNoRows);
        }
        let tx = self.conn.transaction()?;
        let name = title.trim();
        let name = if name.is_empty() { "Bộ đề mới" } else { name };
        let now = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as i64;
        tx.execute(
            "INSERT INTO quiz_decks(title, created_ms) VALUES (?, ?)",
            params![name, now],
        )?;
        let deck_id = tx.last_insert_rowid();
        {
            let mut stmt = tx.prepare(
                "INSERT INTO quiz_questions(deck_id, position, prompt, options_json, correct_json)
                 VALUES (?, ?, ?, ?, ?)",
            )?;
            for (idx, q) in questions.iter().enumerate() {
                let options_json = serde_json::to_string(&q.options).unwrap_or_default();
                let correct_json = serde_json::to_string(&q.correct).unwrap_or_default();
                stmt.execute(params![
                    deck_id,
                    idx as i64,
                    q.prompt,
                    options_json,
                    correct_json
                ])?;
            }
        }
        tx.commit()?;
        Ok(deck_id)
    }

    pub fn save_answer(&mut self, question_id: i64, selected: &[usize]) -> SqlResult<bool> {
        let correct_json: String = self.conn.query_row(
            "SELECT correct_json FROM quiz_questions WHERE id = ?",
            params![question_id],
            |row| row.get(0),
        )?;
        let mut correct: Vec<usize> = serde_json::from_str(&correct_json).unwrap_or_default();
        correct.sort_unstable();
        correct.dedup();
        let mut sel: Vec<usize> = selected.to_vec();
        sel.sort_unstable();
        sel.dedup();
        let is_correct = !correct.is_empty() && correct == sel;
        let selected_json = serde_json::to_string(&sel).unwrap_or_default();
        let now = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis() as i64;
        self.conn.execute(
            "INSERT OR REPLACE INTO quiz_progress (question_id, selected_json, is_correct, updated_ms)
             VALUES (?, ?, ?, ?)",
            params![question_id, selected_json, if is_correct { 1 } else { 0 }, now],
        )?;
        Ok(is_correct)
    }

    pub fn delete_deck(&mut self, deck_id: i64) -> SqlResult<()> {
        self.conn
            .execute("DELETE FROM quiz_decks WHERE id = ?", params![deck_id])?;
        Ok(())
    }
}

fn read_quiz_question(row: &rusqlite::Row<'_>) -> SqlResult<QuizQuestionRecord> {
    let options: String = row.get(2)?;
    let correct: String = row.get(3)?;
    let selected: Option<String> = row.get(4)?;
    let was_correct: Option<i32> = row.get(5)?;
    Ok(QuizQuestionRecord {
        id: row.get(0)?,
        prompt: row.get(1)?,
        options: serde_json::from_str(&options).unwrap_or_default(),
        correct: serde_json::from_str(&correct).unwrap_or_default(),
        selected: selected.and_then(|s| serde_json::from_str(&s).ok()),
        was_correct: was_correct.map(|value| value == 1),
        original_indices: None,
    })
}

// ---------------------------------------------------------------------------
// JNI Wire Bridge Handlers
// ---------------------------------------------------------------------------

pub fn import_quiz_wire(
    file_bytes: &[u8],
    file_ext: &str,
    default_title: &str,
) -> Result<Vec<u8>, String> {
    let (_title, questions, notice) = import_quiz(file_bytes, file_ext, default_title)?;
    encode_import(questions, &notice)
}

pub(crate) fn import_quiz_file_wire(
    path: &Path, ext: &str, title: &str,
) -> Result<Vec<u8>, String> {
    const MAX_FILE_BYTES: u64 = 30 * 1024 * 1024;
    let open_error = |e: std::io::Error| format!("Không thể đọc tệp: {e}");
    let file = File::open(path).map_err(open_error)?;
    if file.metadata().map_err(open_error)?.len() > MAX_FILE_BYTES {
        return Err("Tệp quá lớn (giới hạn 30 MB)".into());
    }
    let file = file.take(MAX_FILE_BYTES);
    let questions = match ext {
        "txt" => parse_source(BufReader::new(file).lines().enumerate().filter_map(|(index, line)| {
            match line {
                Ok(line) => {
                    let line = if index == 0 {
                        line.trim_start_matches('\u{feff}').to_owned()
                    } else {
                        line
                    };
                    plain_quiz_line(&line).then_some(Ok((Cow::Owned(line), false)))
                }
                Err(error) => Some(Err(open_error(error))),
            }
        }))?,
        "pdf" => pdf_questions(crate::pdf_extract::extract_source_lines_from_reader(file))?,
        _ => {
            let mut bytes = Vec::new();
            let mut file = file;
            file.read_to_end(&mut bytes).map_err(open_error)?;
            return import_quiz_wire(&bytes, ext, title);
        }
    };
    let (_, questions, notice) = describe_import(questions, ext, title)?;
    encode_import(questions, &notice)
}

fn encode_import(questions: Vec<QuizQuestion>, notice: &str) -> Result<Vec<u8>, String> {
    let records: Vec<QuizQuestionRecord> = questions
        .into_iter()
        .map(|q| QuizQuestionRecord {
            id: 0,
            prompt: q.prompt,
            options: q.options,
            correct: q.correct,
            selected: None,
            was_correct: None,
            original_indices: None,
        })
        .collect();
    encode_quiz_questions_wire(notice, &records)
}

struct QuizPrng(u64);
impl QuizPrng {
    fn new(seed: u64) -> Self {
        Self(if seed == 0 { 0x853c_49e6_748f_ea9b } else { seed })
    }
    fn next_u64(&mut self) -> u64 {
        self.0 = self.0.wrapping_mul(6_364_136_223_846_793_005).wrapping_add(1_442_695_040_888_963_407);
        self.0
    }
    fn shuffle<T>(&mut self, slice: &mut [T]) {
        for i in (1..slice.len()).rev() {
            let j = (self.next_u64() % (i as u64 + 1)) as usize;
            slice.swap(i, j);
        }
    }
}

fn quiz_pool() -> &'static Mutex<HashMap<String, QuizDatabase>> {
    static POOL: OnceLock<Mutex<HashMap<String, QuizDatabase>>> = OnceLock::new();
    POOL.get_or_init(|| Mutex::new(HashMap::new()))
}

fn with_quiz_db<T>(
    db_path: &str,
    f: impl FnOnce(&mut QuizDatabase) -> SqlResult<T>,
) -> Result<T, String> {
    let mut pool = quiz_pool()
        .lock()
        .map_err(|_| "Lỗi khóa quiz connection pool".to_string())?;
    if !pool.contains_key(db_path) {
        let db = QuizDatabase::open(db_path).map_err(|e| format!("Lỗi mở quiz.db: {e}"))?;
        pool.insert(db_path.to_string(), db);
    }
    let db = pool.get_mut(db_path).expect("checked above");
    f(db).map_err(|e| format!("{e}"))
}

pub fn prepare_practice_session(
    db_path: &str,
    deck_id: i64,
    wrong_only: bool,
    shuffle_questions: bool,
    shuffle_options: bool,
    seed: u64,
) -> Result<Vec<u8>, String> {
    let mut questions = with_quiz_db(db_path, |db| db.load_questions(deck_id, wrong_only))
        .map_err(|e| format!("Lỗi đọc câu hỏi: {e}"))?;
    if questions.is_empty() {
        return Err("Không có câu hỏi hợp lệ trong bộ đề".into());
    }
    let mut rng = QuizPrng::new(if seed == 0 {
        std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos() as u64)
            .unwrap_or(0x42)
    } else {
        seed
    });
    if shuffle_questions {
        rng.shuffle(&mut questions);
    }
    if shuffle_options {
        for q in &mut questions {
            shuffle_question_options(q, &mut rng);
        }
    }
    encode_quiz_questions_wire("", &questions)
}

fn shuffle_question_options(question: &mut QuizQuestionRecord, rng: &mut QuizPrng) {
    if question.options.len() < 2 {
        return;
    }
    let mut original_indices: Vec<usize> = (0..question.options.len()).collect();
    rng.shuffle(&mut original_indices);
    let mut options = std::mem::take(&mut question.options);
    question.options = original_indices.iter().map(|&index| std::mem::take(&mut options[index])).collect();
    let remap = |indices: &[usize]| original_indices.iter().enumerate()
        .filter_map(|(new, old)| indices.contains(old).then_some(new)).collect();
    question.selected = question.selected.as_deref().map(remap);
    question.correct = remap(&question.correct);
    question.original_indices = Some(original_indices);
}

pub(crate) fn practice_order_wire(
    db_path: &str, deck: i64, wrong_only: bool, shuffled: bool, seed: u64,
) -> Result<Vec<u8>, String> {
    review_order_wire(db_path, deck, i32::from(wrong_only), shuffled, seed)
}

pub(crate) fn review_order_wire(
    db_path: &str, deck: i64, mode: i32, shuffled: bool, seed: u64,
) -> Result<Vec<u8>, String> {
    let mut order = with_quiz_db(db_path, |db| db.practice_order(deck, mode))?;
    if shuffled {
        QuizPrng::new(seed).shuffle(&mut order);
    }
    let mut out = binary_header(b'J');
    binary_count(&mut out, order.len())?;
    for (id, correct) in order {
        binary_i64(&mut out, id);
        out.push(if mode == 0 { correct as u8 } else { 255 });
    }
    Ok(out)
}

pub(crate) fn question_flags(db_path: &str, id: i64, flag: i32) -> Result<i32, String> {
    with_quiz_db(db_path, |db| db.question_flags(id, flag))
}

pub(crate) const MAX_PRACTICE_PAGE: usize = 48;

pub(crate) fn practice_page_wire(
    db_path: &str, ids: &[i64], shuffle_options: bool, seed: u64,
) -> Result<Vec<u8>, String> {
    if ids.is_empty() || ids.len() > MAX_PRACTICE_PAGE {
        return Err("Trang câu hỏi không hợp lệ.".into());
    }
    let mut page = with_quiz_db(db_path, |db| db.practice_page(ids))?;
    if shuffle_options {
        for question in &mut page {
            let question_seed = seed ^ (question.id as u64).wrapping_mul(0x9e37_79b9_7f4a_7c15);
            shuffle_question_options(question, &mut QuizPrng::new(question_seed));
        }
    }
    encode_quiz_questions_wire("", &page)
}

pub fn list_decks_wire(db_path: &str) -> Result<Vec<u8>, String> {
    let decks = with_quiz_db(db_path, |db| db.list_decks())
        .map_err(|e| format!("Lỗi đọc danh sách bộ đề: {e}"))?;
    encode_decks_wire(&decks)
}

pub fn load_questions_wire(
    db_path: &str,
    deck_id: i64,
    wrong_only: bool,
) -> Result<Vec<u8>, String> {
    let questions = with_quiz_db(db_path, |db| db.load_questions(deck_id, wrong_only))
        .map_err(|e| format!("Lỗi đọc câu hỏi: {e}"))?;
    encode_quiz_questions_wire("", &questions)
}

pub fn save_deck_wire(db_path: &str, title: &str, questions_bytes: &[u8]) -> Result<i64, String> {
    let questions = decode_quiz_questions_wire(questions_bytes)?;
    with_quiz_db(db_path, |db| db.save_deck(title, &questions))
        .map_err(|e| format!("Lỗi lưu bộ đề: {e}"))
}

pub fn save_answer_wire(
    db_path: &str,
    question_id: i64,
    selected: &[usize],
) -> Result<bool, String> {
    with_quiz_db(db_path, |db| db.save_answer(question_id, selected))
        .map_err(|e| format!("Lỗi lưu đáp án: {e}"))
}

pub fn delete_deck_wire(db_path: &str, deck_id: i64) -> Result<(), String> {
    with_quiz_db(db_path, |db| db.delete_deck(deck_id))
        .map_err(|e| format!("Lỗi xóa bộ đề: {e}"))
}
