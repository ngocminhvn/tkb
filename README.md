# TKB SV — Thời khóa biểu TNUT (Android)

[![Tải APK Release](https://img.shields.io/badge/Download-Release-2ea44f?style=for-the-badge&logo=android&logoColor=white)](https://ngocminhvn.github.io/tkb/TKB-SV.apk) [![Tải APK Dev](https://img.shields.io/badge/Download-Dev-6b7280?style=for-the-badge&logo=android&logoColor=white)](https://ngocminhvn.github.io/tkb/dev/TKB-SV.apk)

Release dành cho sử dụng thường ngày; Dev dành cho thử nghiệm (chỉ tải được sau lần phát hành Dev đầu tiên). [Trang tải cả hai kênh](https://ngocminhvn.github.io/tkb/).

Ứng dụng Android mã nguồn mở để xem **thời khóa biểu, lịch thi và ghi chú môn học** cho sinh viên Đại học Kỹ thuật Công nghiệp Thái Nguyên (TNUT).

- Lấy dữ liệu theo phiên đăng nhập **trực tiếp** từ [portal.tnut.edu.vn](https://portal.tnut.edu.vn), không qua API/máy chủ trung gian do dự án vận hành.
- TKB tự lấy danh sách học kỳ TNUT, ưu tiên kỳ hiện tại và bỏ qua những kỳ có ngày kết thúc đã xác minh. Mặc định hiển thị tất cả học kỳ. Chạm dòng Học kỳ để mở menu và chọn một hoặc nhiều kỳ. Chữ màu chủ đề đánh dấu các kỳ đang chọn. Lịch hiển thị thay đổi ngay, phạm vi đồng bộ giữ nguyên. Lịch rỗng hợp lệ không cảnh báo hoặc xóa cache. Timeline vẫn bắt đầu từ hôm nay.
- Lịch thi chưa công bố (API trả thành công nhưng rỗng) không tạo cảnh báo đồng bộ; giữ nguyên lịch thi đã lưu. Chỉ cảnh báo lỗi mạng, HTTP, dữ liệu hoặc ghi cache thực sự.
- Lưu dữ liệu trong **Rust SQLite** để xem offline; giữ cache cũ khi đồng bộ lỗi. Tab Thông tin hiển thị tổng quan học tập (GPA hệ 4, tín chỉ đạt tích lũy từ cache bảng điểm, số buổi thi đã lưu); không gọi thêm API bảng điểm, hiển thị dấu — nếu chưa có cache.
- Giao diện **Kotlin + Jetpack Compose (Material 3 Expressive 1.5)**, vuốt ngang trên nội dung hoặc chạm thanh Liquid Glass để chuyển trang, giữ hai cạnh cho Android Back; bỏ vuốt đổi ngày trên timeline, ngày tròn 36dp, các hàng thao tác đồng bộ tối thiểu 88dp và Liquid Glass giữ nguyên; nghiệp vụ lịch, giao thức dữ liệu TNUT và xử lý gói cập nhật chạy bằng **Rust** qua JNI.
- **Chỉ hỗ trợ Android và TNUT** tại thời điểm tài liệu này được cập nhật. Kiến trúc có interface cho trường khác nhưng chưa bật đổi trường.

> **Dành cho AI/code agent:** Đọc [AGENTS.md](AGENTS.md) trước khi sửa. File này xác định nơi chịu trách nhiệm cho từng tính năng, luồng dữ liệu, các bất biến về SQLite/JNI và bộ test bắt buộc.

Material 3 Expressive **1.5.0 stable** (Compose BOM **2026.11.01**, compileSdk **37.1**) cho giao diện Compose, motion và nút morphing với dáng bo góc nhỏ (12–16dp), phản hồi chạm và LoadingIndicator. **Giữ nguyên hình dạng card và bố cục chính; các hộp thoại trong app dùng chung giao diện `AppDialog` (24dp, tiêu đề 20sp, nút viên thuốc)**; không áp dụng bo góc tròn quá mức toàn cục. Liquid Glass nguyên bản vẫn làm nền và thanh điều hướng. Widget thời khóa biểu cũ vẫn có trong danh sách widget Android.

## Tính năng hiện có

- Ba tab chính gồm Thông tin, Thời khóa biểu và Cài đặt. Hồ sơ TNUT hiển thị thông tin cá nhân, khóa học và cố vấn. Nhấn làm mới ở tab Thông tin để cập nhật hồ sơ. Dữ liệu hồ sơ lưu trong tùy chọn mã hóa, xóa khi đăng xuất hoặc đổi tài khoản.

- Đăng nhập TNUT, làm mới phiên/token; thông báo rõ khi phiên không còn hợp lệ.
- Lịch học cuộn dọc từ hôm nay (không mở các ngày cũ); tải thêm ngày theo từng nhóm khi cuộn, chọn ngày/tuần và xem lịch tháng.
- Xem môn, tiết/giờ, phòng, giảng viên, lớp/nhóm và ghi chú riêng cho buổi học.
- Nút xuất lịch ở Home ghi lịch học/lịch thi từ hôm nay, theo học kỳ đang chọn, vào lịch Android có quyền ghi (Google Calendar hoặc lịch thiết bị nếu có). Chỉ đọc cache, xin quyền lịch theo thao tác người dùng, bỏ qua sự kiện TKB đã xuất và không tự đồng bộ hoặc xóa lịch cũ.
- Đồng bộ lịch học và lịch thi; lịch học chỉ lưu những buổi từ hôm nay trở đi, giữ tuần hiện tại và các tuần tương lai. Xem lịch thi giữa kỳ/cuối kỳ, phân trang dữ liệu portal.
- Lưu lịch học, lịch thi, ghi chú trên thiết bị, sử dụng lại khi không có mạng.
- Khi mở app, hiển thị lịch đã lưu trong lúc đồng bộ. Sau lần đăng nhập đầu, lịch học tự tải mỗi ngày từ 06:30 giờ Việt Nam, lịch thi tự tải theo chu kỳ riêng 24 giờ. Khi tự đồng bộ lỗi, app thử lại tối đa ba lần với khoảng chờ 5, 15 và 30 phút khi đang mở hoặc quay lại ứng dụng. Nút đồng bộ tải cả hai loại lịch.
- Nhắc lịch hôm nay/ngày mai, widget thời khóa biểu và widget Tiết học tiếp theo. Lịch thi sắp tới có đếm ngược theo giờ Việt Nam.
- Xem điểm học kỳ, điểm tổng kết hệ 10 / hệ 4, điểm chữ, chi tiết điểm thành phần và điểm tích lũy GPA toàn khóa, lưu cache offline tại Cài đặt → Công cụ. GPA tích lũy lấy nguyên bộ số của học kỳ mới nhất có dữ liệu từ portal, kể cả khi đọc cache cũ; thống kê học kỳ có thể mở rộng để xem tích lũy và rèn luyện. Nút tải xuống cạnh ô tìm kiếm lưu toàn bộ bảng điểm thành CSV UTF-8 qua trình chọn nơi lưu của Android.
- Luyện thi trắc nghiệm offline (import bộ đề DOCX, PDF, TXT, JSON) tại Cài đặt → Công cụ.
- Chế độ giao diện sáng/tối, tự kiểm tra Release tối đa một lần mỗi 24 giờ và kiểm tra Release/Dev thủ công theo yêu cầu.

## Sơ đồ kiến trúc

```text
Android UI (Compose)
  ├─ MainActivity → SchoolRegistry → SchoolSession
  ├─ LoginScreen / TimetableViewModel / SettingsScreen
  └─ quan sát SchoolRepository (Flow)
                      │
       ┌──────────────┴──────────────┐
       │                             │
TNUT HTTP/Authentication        Rust SQLite
Retrofit + OkHttp               tkb.db (schema v5)
TnutApiClient                   cache, lịch thi, ghi chú
TnutApi / TnutRepository             ▲
       │                             │
       └─ HTTP response bytes ─→ RustPortalCore (JNI)
                                  └─ rust-core/src/portal.rs
                                     kiểm tra + ánh xạ
                                     └─ binary TKB1 → bản ghi Kotlin

RustScheduleCore (JNI) → rust-core/src/lib.rs
  chuẩn bị timeline theo lô, chuyển tuần, quyết định tự đồng bộ, phân trang, nội dung nhắc và bố cục widget

rust-core/src/update.rs
  xác minh SHA-256 và giải nén gói cập nhật APK
```

Kotlin quản lý giao diện, HTTP/TLS trực tiếp với TNUT, khóa làm mới phiên, Keystore và các API hệ thống Android. Rust tạo phần thân yêu cầu lịch học/lịch thi, đọc phản hồi đăng nhập, ảnh đại diện và lịch, quyết định phân trang, loại trùng và ghi toàn bộ các trang lịch thi theo từng nguồn, ghi lịch hợp lệ vào SQLite và chọn bước làm mới phiên. Bộ cập nhật dùng Rust để đọc manifest phát hành, xác minh SHA-256 và giải nén XZ. Endpoint lịch học lọc theo học kỳ. Rust loại các tuần và buổi học đã qua theo giờ Việt Nam trước khi lưu vào SQLite.

## Bản đồ thư mục (đọc trước khi sửa)

| Đường dẫn | Trách nhiệm chính | Khi nào cần mở? |
| --- | --- | --- |
| `app/` | Module Android, cấu hình build, mã Kotlin/Compose, resources và test JVM | Sửa APK, giao diện, Android integration |
| `app/src/main/java/com/sv/tnu/` | Mã nguồn ứng dụng; `MainActivity.kt` là điểm tạo DB, session và điều hướng | Luồng khởi động/đăng nhập/điều hướng |
| `.../data/` | `AppDatabase.kt`: model, hợp đồng DAO và adapter SQLite Rust; `AuthStore.kt`: token, tài khoản và cài đặt cục bộ | SQLite, offline, lưu ghi chú, thiết lập |
| `.../schools/` | Contract chung `SchoolProvider.kt` và danh sách `SchoolRegistry.kt` | Thêm/chỉnh cách tích hợp trường |
| `.../schools/tnut/` | API TNUT, OkHttp/Retrofit, model, đăng nhập, refresh và đồng bộ lịch vào SQLite | Lỗi portal, token, lịch học/lịch thi |
| `.../rust/` | Adapter Kotlin ↔ Rust JNI; giải mã nhị phân `TKB1` thành database Entity | Thay đổi kiểu dữ liệu / giao thức JNI |
| `.../ui/` | Compose, ViewModel, lịch tuần/ngày, login, cài đặt, chọn ngày, dialog cập nhật | Giao diện, cuộn/chuyển ngày, trạng thái tải |
| `.../ui/components/` | Thành phần giao diện dùng lại, ví dụ avatar | Sửa UI tái sử dụng |
| `.../ui/glass/` | Hiệu ứng Liquid Glass trong UI | Sửa hiệu ứng hiển thị |
| `.../ui/theme/` | Theme và màu Compose | Sáng/tối, màu sắc |
| `.../notifications/` | Lên lịch và hiển thị nhắc lịch, receiver khởi động lại | Thông báo hôm nay/ngày mai |
| `.../widget/` | Widget Android/RemoteViews, chuyển ngày, đọc dữ liệu SQLite | Widget ngoài màn hình chính |
| `.../update/` | Kiểm tra, tải, xác thực và cài APK cập nhật | Cơ chế cập nhật ứng dụng |
| `app/src/main/res/` | Drawable, XML widget/layout, string, color, theme Android | Tài nguyên đồ họa/XML |
| `rust-core/` | Rust crate, Cargo manifest/lock và nghiệp vụ độc lập Android | Thay đổi xử lý dữ liệu Rust |
| `rust-core/src/lib.rs` | Ngày tháng, lịch tuần, lịch tháng, giờ học/thi, helper thuần Rust | Logic thời gian |
| `rust-core/src/portal.rs` | Kiểm tra và ánh xạ JSON TNUT, phân trang/chống trùng, tạo binary `TKB1` | Sai dữ liệu lịch, lịch thi |
| `rust-core/src/update.rs` | Kiểm tra SHA-256 rồi giải nén hoặc chép APK đã xác thực | Tải và chuẩn bị cập nhật |
| `rust-core/src/android.rs` | Hàm JNI export cho ứng dụng Android | Chữ ký hàm JNI, giao tiếp native |
| `scripts/` | `build-rust-android.sh` tạo thư viện `libtkb_core.so` cho 4 ABI | Biên dịch thư viện Rust Android |
| `.github/workflows/build.yml` | Build Rust 4 ABI, đóng gói APK Release có chữ ký và triển khai GitHub Pages | Build Actions, đóng gói, phát hành |
| `gradle/` | Gradle wrapper và version catalog `libs.versions.toml` | Thay phiên bản dependencies |
| `docs/` | Tài liệu hướng dẫn kiến trúc mở rộng, hiện có `ADDING_SCHOOL.md` | Thêm trường mới |
| `AGENTS.md` | Chỉ dẫn cho AI: bản đồ file, ràng buộc, chuỗi phụ thuộc | **Đọc trước mọi thay đổi** |

`.../` trong bảng là viết tắt của `app/src/main/java/com/sv/tnu/`. Sơ đồ trên phản ánh **mã nguồn hiện tại**, không phải kiến trúc dự kiến.

## Tra nhanh: sửa tính năng nào ở đâu?

| Mục tiêu | File nên đọc/sửa trước |
| --- | --- |
| Cuộn ngày, chuyển tuần, chọn ngày trên lịch | `ui/TimetableScreen.kt`, `ui/WeekDatePicker.kt` |
| Dữ liệu hiển thị và trạng thái đồng bộ trên màn hình chính | `ui/TimetableScreen.kt` (TimetableViewModel), `ui/MainScreen.kt` |
| Đăng nhập, token hết hạn / HTTP 401 | `schools/tnut/TnutApiClient.kt`, `TnutSchoolProvider.kt`, `ui/LoginScreen.kt`, `data/AuthStore.kt` |
| Dữ liệu lịch học/lịch thi trả sai hoặc trùng | `schools/tnut/TnutRepository.kt`, `rust/RustPortalCore.kt`, `rust-core/src/portal.rs` |
| Tải chậm, parser, thời gian/ngày tháng | `rust-core/src/lib.rs`, `portal.rs`, `ui/TimetableScreen.kt` |
| Ghi chú, lịch offline, migration | `data/AppDatabase.kt`, `schools/tnut/TnutRepository.kt` |
| Nhắc lịch hoặc widget | `notifications/ScheduleReminders.kt`, `widget/TimetableWidgetProvider.kt` |
| Giao diện, màu, hiệu ứng | `ui/`, `ui/glass/`, `ui/theme/`, `res/` |
| Cập nhật APK / GitHub Pages | `update/`, `.github/workflows/build.yml` |

Các đường dẫn rút gọn trong bảng tính từ `app/src/main/java/com/sv/tnu/`, trừ `rust-core/` và `.github/`.

## Lưu ý kỹ thuật không được phá vỡ

1. `applicationId = com.tkb.sv`, namespace Kotlin `com.sv.tnu`; minSdk 24, targetSdk 35. Đổi ID hoặc chữ ký sẽ ảnh hưởng khả năng cập nhật APK.
2. SQLite Rust dùng `tkb.db`, **schema version 5**, có migration 1→2→3→4→5. V5 giữ nguyên cột/index và TKB1, đổi khóa buổi học thành (học kỳ, ID portal, ngày chuẩn hóa, tiết bắt đầu). Ghi chú cũ ánh xạ đúng dòng cache v4 còn tồn tại; ghi chú không có dòng được giữ dưới namespace legacy riêng. Không hỗ trợ hạ về APK v4; sau nâng cấp hãy đồng bộ để khôi phục các buổi đã bị ghi đè. Không dùng destructive migration, không xóa ghi chú/cache người dùng khi đồng bộ lỗi.
3. Kiểm tra dữ liệu portal **trước** transaction thay lịch. Hai nguồn lịch học và lịch thi độc lập; lỗi một nguồn không được xóa dữ liệu nguồn kia.
4. Android dùng JNI Rust với kết quả nhị phân `TKB1` (không còn vòng JSON → Rust → JSON); nếu sửa encoder/decoder phải cập nhật **cả hai phía**.
5. Trường thứ hai chưa được bật vì cache/tài khoản chưa tách theo trường và sinh viên. Đọc [docs/ADDING_SCHOOL.md](docs/ADDING_SCHOOL.md).
6. Không đưa mật khẩu, token, thông tin sinh viên hoặc keystore lên log, issue hay tài liệu.

## Build

Database hiện chạy qua `rusqlite` trong `rust-core/src/database/`, JNI batch
`TKB1T/TKB1E/TKB1N/TKB1C` và `RustCacheStore` triển khai toàn bộ `TkbDao`.
Giữ `tkb.db`, schema v5. Rust đọc tuần, buổi học và bảng tiết của các học kỳ đang hiển thị trong một transaction, rồi trả snapshot TKB1T cho ViewModel trên luồng nền. Lịch thi và ghi chú có luồng cập nhật riêng. Khi tắt lịch thi ở trang chủ, Cài đặt chỉ đọc số lượng và tải chi tiết khi mở hộp thoại.

Danh mục TNUT được Rust chuẩn hóa theo ngày Việt Nam. Đồng bộ bỏ qua các học kỳ có ngày kết thúc đã xác minh, kể cả khi nhiều học kỳ giao nhau. Chế độ **Tất cả** vẫn hiển thị sự kiện tương lai có trong cache của kỳ cũ. Dọn lịch quá ngày của kỳ cũ chỉ chạy sau khi tải được danh mục đầy đủ, xác định kỳ hiện tại và xác nhận có lịch học mới hợp lệ. Lịch thi hoãn, mục chưa xác minh được ngày, ghi chú, bảng điểm và bộ đề được giữ lại.

Rust SQLite mở trực tiếp cơ sở dữ liệu `tkb.db` của các bản dùng Room trước đây.
Xem [tiến độ và giới hạn kiểm thử](docs/RUST_MIGRATION.md).

Yêu cầu: JDK 17, Gradle 9.4.1 như CI, Android SDK/NDK tương thích, Rust toolchain và `cargo-ndk`. Đứng tại thư mục gốc repository:

```bash
# Kiểm tra mã Rust
cargo test --locked --manifest-path rust-core/Cargo.toml
cargo clippy --locked --manifest-path rust-core/Cargo.toml --all-targets -- -D warnings

# Biên dịch thư viện Rust cho arm64-v8a, armeabi-v7a, x86_64, x86
cargo install cargo-ndk --locked
bash scripts/build-rust-android.sh

# Build APK Release
gradle assembleRelease
```

`app/build.gradle.kts` **chặn build** nếu thiếu `app/src/main/jniLibs/<ABI>/libtkb_core.so`. Thư mục `jniLibs` chứa đầu ra được tạo từ script, không phải nguồn Rust cần sửa trực tiếp. Xem thêm [rust-core/README.md](rust-core/README.md).

### CI/phát hành

- [`build.yml`](.github/workflows/build.yml): chạy tay (bỏ chọn Release = Dev, chọn Release = Release) hoặc marker CI đã cấu hình. Hai kênh đều build R8, Rust 4 ABI và dùng cùng chữ ký/app ID; versionCode vẫn tăng theo run number. Tên phiên bản `1.0.<run>dev` hoặc `1.0.<run>R`.
- GitHub Pages giữ bản mới nhất của mỗi kênh. Release dùng đường dẫn `TKB-SV.apk` và `update.json` cũ để các bản đang cài tiếp tục cập nhật; Dev dùng `dev/TKB-SV.apk` và `dev/update.json`. Mỗi lần build chỉ thay kênh được chọn, giữ kênh kia.
- Trong app: tự kiểm tra ngầm **Release** tối đa một lần mỗi 24 giờ khi vào hoặc quay lại màn hình chính, cả khi lần kiểm tra trước lỗi; bấm thông tin phiên bản để kiểm tra Release, giữ lâu để kiểm tra Dev. Không hạ versionCode hoặc tự chuyển sang Dev.
- Push README hoặc source thông thường không tự build. Không coi build thành công khi chưa kiểm tra Actions.

## Bảo mật và giới hạn

Ứng dụng sử dụng portal TNUT làm nguồn dữ liệu tài khoản; credentials/token nằm trong bộ nhớ được bảo vệ trên thiết bị qua `EncryptedSharedPreferences`, lịch và ghi chú nằm trong SQLite. Không có dịch vụ trung gian do dự án vận hành để sao chép dữ liệu lịch. Việc mở rộng sang trường khác cần thiết kế cách ly tài khoản, cache và migration trước khi cho phép chuyển trường.

## Đóng góp / giao việc cho AI

Khi nhờ AI chỉnh repo, đưa yêu cầu cụ thể và yêu cầu đọc [AGENTS.md](AGENTS.md). AI cần chỉ rõ **đường đi dữ liệu, file dự định sửa, test liên quan, rủi ro đối với cache/login/JNI và kết quả build thực tế**; tránh đổi kiến trúc hoặc viết lại hàng loạt nếu chỉ cần sửa một hành vi.

## Ôn tập trắc nghiệm offline

Từ tab **Cài đặt → Công cụ → Ôn tập**, người dùng có thể import **DOCX, PDF có lớp văn bản, TXT và JSON**, xem trước/chỉnh đáp án, rồi lưu bộ đề và luyện tập không cần Internet. DOCX nhận trực tiếp các lựa chọn có chữ đỏ (định dạng `w:color` trong run); TXT/PDF nhận đáp án dạng `Đáp án: A, C`; JSON nhận `questions[]`, `options[]` và `answer` / `correct`. PDF scan không có lớp chữ cần OCR và không hỗ trợ trong phiên bản này; PDF có chữ màu đỏ hiện **chỉ trích xuất chữ, chưa nhận được màu**.

- Các câu thiếu đáp án bắt buộc xác nhận/chọn đáp án trước khi lưu.
- Bộ đề, câu trả lời gần nhất, điểm số và câu sai lưu trong `quiz.db` qua Rust SQLite. Khi luyện đề, app đọc tối đa 48 câu mỗi trang, nạp trước các trang liền kề và giữ thứ tự câu cùng thứ tự đáp án ổn định trong suốt phiên.
- Trong **Ôn tập thông minh**, chọn câu sai, câu tự đánh dấu khó, câu đã đánh dấu hoặc thi thử 15/30/60 phút. Thi thử tự nộp khi hết giờ, giữ câu trả lời khi đổi cấu hình màn hình trong phiên Android hiện tại và hiển thị kết quả mà không ghi đè tiến độ luyện tập.
- `ui/QuizScreen.kt`: thư viện đề, chế độ ôn tập, nhập đề và thi thử. Dấu câu khó và dấu lưu nằm trong bảng bổ sung của `quiz.db`.
- `quiz/QuizImporter.kt`: SAF sao chép theo khối vào tệp tạm riêng (tối đa 30 MB). Rust đọc TXT theo dòng và xử lý PDF/DOCX/JSON. Tệp tạm được dọn sau khi nhập. Giải nén `word/document.xml` giới hạn 20 MiB và DOCX tối đa 32.768 mục ZIP.
- `rust-core/src/quiz.rs` + `rust/RustQuizCore.kt`: trích xuất văn bản PDF bằng bộ trích xuất Rust dựa trên `lopdf`, parse DOCX/XML/TXT/JSON, lọc chữ đỏ, wire format nhị phân TKB1, quản lý SQLite quiz.db qua rusqlite.
- Đã loại bỏ hoàn toàn dependency Java `pdfbox-android`; toàn bộ quy trình đọc tệp, trích xuất text, parse và lưu trữ đều do Rust xử lý.
- Không có endpoint upload đề hoặc API OCR; tệp chỉ được xử lý cục bộ khi người dùng chọn.

Dạng TXT/PDF văn bản ví dụ:

```text
Câu 1: Thủ đô Việt Nam là đâu?
A. Huế
B. Hà Nội
C. Đà Nẵng
Đáp án: B
```

Với JSON, chỉ số đáp án dạng số là **0-based**, ký tự là **A/B/C/...**.


### DOCX nhiều dòng

Trình nhập DOCX tách nhãn A/B/C/D kể cả khi nhãn đứng trên một dòng riêng và lựa chọn là nhiều dòng C++, cũng như trường hợp nhiều lựa chọn gộp trong một đoạn, đáp án không đúng thứ tự hoặc câu hỏi chỉ có số (\`491.\`). Dấu màu đỏ được tính theo từng run định dạng OOXML chứ không theo màu chung của cả đoạn. Một số nhãn "a." được Word lưu ở \`w:numPr\` thay vì văn bản cũng được khôi phục. Câu không có màu đỏ cần được xác nhận thủ công; nút lọc câu thiếu đáp án trong màn hình xem trước giúp sửa nhanh. Khi file gốc tô đỏ nhiều lựa chọn, ứng dụng hiển thị cảnh báo để người dùng kiểm tra.

### MD3 Expressive experimental controls (revert-safe)
- Compose TimePickerDialog 24h cho giờ nhắc hôm nay/ngày mai, chuyển đồng hồ/bàn phím; lưu dữ liệu vào AuthStore và gọi ScheduleReminders.syncAll giống trước.
- Connected ToggleButton group cho chế độ Sáng/Tối, vẫn lưu trong AuthStore; chiều cao nút 40dp.
- Màn Ôn tập chỉ giữ một thẻ **Import đề**, sử dụng cùng trình chọn file và `QuizImporter` cho DOC/DOCX/PDF; không có nút Import nhanh trùng chức năng.
- Các thay đổi thử nghiệm nằm riêng một commit, có thể git revert mà không ảnh hưởng commit vuốt tab hoặc thẻ Cài đặt gọn 72dp.
