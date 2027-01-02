# AGENTS.md — Hướng dẫn đọc và sửa repository TKB SV cho AI

## 0. Quy tắc bắt đầu

Tài liệu này áp dụng cho **toàn bộ repository `ngocminhvn/tkb`**. Trước khi chỉnh sửa:

0. Luôn lấy code mới nhất xuống máy rồi mới bắt đầu làm việc.
1. Đọc `README.md`, sau đó tìm module bằng **bản đồ thư mục** và **bảng định tuyến công việc** bên dưới.
2. Mở các file **thực tế** ở nhánh đang làm. File này chỉ mô tả baseline; **code mới nhất là nguồn sự thật**.
3. Truy vết đường dữ liệu từ UI → provider/repository → HTTP hoặc SQLite qua Rust/JNI, rồi mới sửa.
4. Sửa phạm vi nhỏ nhất có thể; giữ nguyên hành vi khác và dữ liệu của người dùng. Không tự ý chuyển đổi UI sang Rust hoặc thay thế SQLite.
5. Sau khi sửa, chạy những test thích hợp; ghi rõ test nào **đã chạy**, **chưa chạy** và lý do. Không báo build/pass nếu chưa xác minh.
6. Khi sửa một đường dẫn, cập nhật hướng dẫn tương ứng trong `README.md`/`AGENTS.md` để agent kế tiếp không dựa vào tài liệu lỗi thời.

### Quy trình bắt buộc

- Trước khi động vào bất kỳ file nào hoặc bắt đầu công việc, BẮT BUỘC phải chạy `git pull` để lấy code mới nhất về trước.
- Làm trực tiếp trên `main`. Không tạo nhánh mới.
- Không tạo APK debug, kể cả để kiểm thử. Dùng các bài test Rust/JNI và build Release khi cần APK.
- Khi thay đổi file thì chú ý bảo toàn hoặc nâng cấp, ưu tiên Rust, không thay thế bằng công nghệ hoặc thư viện khác.
- Kiểm thử chỉ thực hiện cục bộ trên máy của agent/nhà phát triển (test cục bộ), tuyệt đối không commit và không push các file test/module test lên repo.
- Viết tên hàm, biến, method rõ ràng, chuẩn xác theo đúng chức năng nghiệp vụ kỹ thuật; tuyệt đối không đặt tên riêng, tên tùy tiện hoặc thiếu ý nghĩa chức năng.
- Các file và logic xử lý API mạng portal phải đặt theo trường duy nhất hiện đang được hỗ trợ là TNUT (`schools/tnut/`, `TnutApi.kt`, `TnutApiClient.kt`, `TnutRepository.kt`, `TnutSchoolProvider.kt`).
- Khi hoàn tất và kiểm tra xong, commit rồi push thẳng lên `origin/main` để GitHub Actions build. Kiểm tra trạng thái workflow và báo lại.

### Quy tắc thiết kế giao diện TKB SV (bắt buộc)

- Dùng `ui/components/AppHeader.kt` cho khung top bar, nút tròn quay lại/làm mới, viền avatar và card tổng quan dùng gradient; không sao chép lại các style này trong từng màn hình.

- Ưu tiên mật độ thông tin hợp lý, dễ đọc và trải nghiệm sử dụng thực tế; không thu nhỏ chữ hoặc vùng chạm quá mức chỉ để tiết kiệm diện tích.
- Không tự thêm icon trang trí, badge, mô tả, card hoặc lớp bao quanh không cần thiết.
- Không lạm dụng gradient, shadow và Liquid Glass; chỉ dùng hiệu ứng có mục đích, giữ bản sắc hiện tại.
- Không tự đổi theme, font hoặc màu chủ đạo khi người dùng không yêu cầu.
- Tái sử dụng component hiện có (AppCardDefaults, AppDialog và các component chung) trước khi tạo component mới.
- Dữ liệu nghiệp vụ hiển thị phải lấy từ API portal hoặc cache hợp lệ của API; không tự suy diễn, tự gán điểm, kết quả, học kỳ hay dữ liệu thiếu. Chỉ chuyển đổi định dạng hoặc ánh xạ đã được xác minh/duyệt.
- Kiểm tra Dark/Light Mode, tên môn dài, dữ liệu trống và khả năng đọc khi tăng cỡ chữ. Giữ vùng chạm tối thiểu 48dp cho thao tác tương tác.
- Không áp dụng máy móc phong cách thiết kế website vào Android; ưu tiên Material 3, các quy ước Android và tính nhất quán với giao diện TKB SV.

### Những điều bắt buộc giữ nguyên, trừ khi yêu cầu có nêu rõ và đã có phương án migrate/test

- Android `applicationId = "com.tkb.sv"`; Kotlin namespace `com.sv.tnu`; chữ ký Release và khả năng cài đè.
- SQLite `tkb.db`, schema **v5**, migrations 1→2→3→4→5; ghi chú, lịch học, lịch thi và cache offline đã lưu.
- Tài khoản/token lưu cục bộ bằng `EncryptedSharedPreferences`; **không log hoặc gửi** password, access/refresh token sang endpoint khác.
- HTTP đi trực tiếp portal TNUT; không chèn proxy/máy chủ trung gian thu thập thông tin đăng nhập.
- Hợp đồng JNI, thư viện `libtkb_core.so` cho 4 ABI, format nhị phân **`TKB1`** thống nhất cả Rust/Kotlin.
- Lịch học và lịch thi có cơ chế đồng bộ riêng; lỗi network/401/JSON rỗng không được tự động xóa cache hợp lệ.
- Chưa bật đổi trường: trước tiên phải cách ly dữ liệu theo `schoolId + accountId` và migrate tương thích.
- Không làm lộ, thay thế hoặc tự đăng tải material ký APK/keystore. Không sử dụng destructive migration để "fix nhanh".

## 1. Bản đồ thư mục thực tế

Backend hiện tại là `rusqlite` qua `RustCacheStore` (triển khai đầy đủ TkbDao).
`AppDatabase.get` giữ singleton DAO, mở file `tkb.db` lazily trên IO.
Snapshot Flow đọc tuần, buổi học và bảng tiết theo học kỳ trong một transaction Rust. Lịch thi và ghi chú có invalidation độc lập. Migrations trong `rust-core/src/database/` giữ tương thích với cơ sở dữ liệu của bản Room cũ.
Kiểm thử cài đè trên Android khi thay đổi lớp lưu trữ.

Gốc Kotlin dưới `app/src/main/java/com/sv/tnu/`. Các đường dẫn bắt đầu bằng `.../` bên dưới được tính từ thư mục này.

| Thư mục/file | Sở hữu trách nhiệm | Không nên đặt logic gì ở đây? |
| --- | --- | --- |
| `app/src/main/java/com/sv/tnu/MainActivity.kt` | Entry point, khởi tạo AuthStore/SQLite, tạo SchoolSession, NavHost/login/main | Mapping JSON portal, SQL migration |
| `.../data/AppDatabase.kt` | Model, hợp đồng DAO, `CachedSchedule` và khởi tạo `RustCacheStore` | Network/Compose |
| `.../data/AuthStore.kt` | Preferences mã hóa, session tokens, học kỳ, thiết lập giao diện/nhắc lịch/đồng bộ | Gọi trực tiếp portal |
| `.../schools/SchoolProvider.kt` | Interface `SchoolProvider`, `SchoolSession`, `SchoolRepository`, ID/model chung | Hardcode UI TNUT |
| `.../schools/SchoolRegistry.kt` | Danh sách school providers, chọn provider theo ID | Quy tắc SQL/HTTP |
| `.../schools/tnut/TnutApi.kt` | Endpoint Retrofit, form đăng nhập và chuyển response bytes vào Rust | Compose, chỉnh DB |
| `.../schools/tnut/TnutApiClient.kt` | OkHttp/Retrofit setup; auth header, HTTP 401 và logical 401, khóa refresh, thi hành quyết định gắn header và làm mới phiên của Rust | View/layout |
| `.../schools/tnut/TnutSchoolProvider.kt` | Adapter kết nối login/session + repository TNUT | Logic trường khác |
| `.../schools/tnut/TnutRepository.kt` | Điều phối HTTP lịch/thi, gọi Rust kiểm tra và ghi SQLite, xử lý avatar và ghi chú | Vẽ UI và thay định nghĩa JNI trực tiếp |
| `.../rust/RustPortalCore.kt` | JNI Android bridge nhận raw HTTP bytes; `PortalBinaryDecoder` đọc `TKB1` thành Entity | Retrofit, Compose |
| `.../rust/RustScheduleCore.kt` | Wrapper JNI gọi trực tiếp `libtkb_core.so` cho ngày/tuần/tháng/giờ | Room transaction |
| `.../ui/LoginScreen.kt` | Compose login, `LoginViewModel` và thông báo đăng nhập | OkHttp interceptor |
| `.../ui/MainScreen.kt` | Khung điều hướng, animation chỉ một composition; GlassTabBar sở hữu lớp kính chọn tab (chỉ một animation trên mỗi thay đổi);  mở cài đặt và update | TNUT parsing |
| `.../ui/GradesScreen.kt` | Màn hình xem điểm, GPA tích lũy, điểm học kỳ, điểm thành phần và bộ lọc học kỳ | Gọi HTTP trực tiếp |
| `.../grades/` | `GradeModels.kt`, `GradeRepository.kt`, `GradeViewModel.kt`: parse điểm portal và cache qua Rust/TKB1G; `rust-core/src/grades.rs` chuẩn hóa thứ tự kỳ và lấy snapshot tích lũy mới nhất, `RustGradeCore.kt` sửa overview của cache TKB1G cũ khi decode; không tự tính GPA/xếp loại | Hardcode giao diện |
| `.../ui/TimetableScreen.kt` | `TimetableViewModel`, snapshot Rust theo học kỳ và dựng timeline nền, Compose list, state chọn ngày, scroll, gesture, thẻ buổi học và ghi chú | HTTP transport và schema DB |
| `.../ui/WeekDatePicker.kt` | Thanh ngày, chọn ngày/tuần, lịch tháng, thao tác kéo/chạm | Lấy token/API |
| `.../ui/SettingsScreen.kt` | Compose cài đặt giao diện, nhắc lịch, tài khoản, kiểm tra cập nhật (đã bỏ chỉnh số tuần) | SQL migration |
| `.../ui/UpdateDialog.kt` | UI hộp thoại cập nhật APK | Tải file HTTP |
| `.../ui/components/AppDialog.kt` | Giao diện dialog dùng chung, nút chính/phụ, loading; bộ chọn giờ giữ TimePickerDialog gốc với cùng tiêu đề và shape | Nghiệp vụ, cache, API |
| `.../ui/components/UserAvatar.kt` | Composable avatar dùng lại | Auth protocol |
| `.../ui/glass/LiquidGlass.kt` | Hiệu ứng/liquid glass trên Compose, giữ nguyên nền và lens | Nghiệp vụ portal |
| `.../ui/expressive/ExpressiveClick.kt` | Motion chạm Expressive cho card và row; giữ đúng bán kính card trước #397 cùng Liquid Glass | Nghiệp vụ, API, DB |
| `.../ui/theme/Theme.kt` | Theme Compose | Xử lý lịch |
| `.../notifications/ScheduleReminders.kt` | AlarmManager, thông báo, receivers lên lịch lại sau reboot/time change | Đồng bộ portal trong background |
| `.../widget/TimetableWidgetProvider.kt` | AppWidgetProvider/RemoteViews, widget ngày & query SQLite | Màn hình Compose |
| `.../update/AppUpdateManager.kt` | HTTP cập nhật, gọi Rust xác minh/giải nén, chuyển APK cho trình cài đặt | UI state |
| `.../update/AppUpdateViewModel.kt` | Trạng thái tải/kiểm tra update cho Compose | Portal TNUT |
| `app/src/main/res/drawable/` | Icon, nền, hình XML | UI ViewModel |
| `app/src/main/res/layout/` | Layout XML dành cho widget | Compose timetable chính |
| `app/src/main/res/values*/` | String, color, theme XML | Logic dữ liệu |
| `app/src/main/res/xml/` | Cấu hình widget và FileProvider | Nghiệp vụ lịch |
| `app/src/main/AndroidManifest.xml` | Permission, Activity, FileProvider, notification/widget receivers | SQL |
| `rust-core/src/lib.rs` | Pure Rust: chuẩn hóa ngày, tuần 7 ngày, lịch tháng, đổi ngày, thời gian học/thi | JNI/Android Context |
| `rust-core/src/portal.rs` | Tạo body lịch học/thi, đọc phản hồi TNUT và manifest phát hành, chống trùng, phân trang và mã hóa `TKB1` | Gọi mạng, mật khẩu |
| `rust-core/src/update.rs` | Xác minh checksum và giải nén XZ cho APK tải về | HTTP, cài APK |
| `rust-core/src/android.rs` | `extern "system"` JNI entrypoints tương ứng wrapper Kotlin | UI, persistence |
| `rust-core/Cargo.toml`, `Cargo.lock` | Cấu hình & khóa dependency Rust | Android UI |
| `scripts/build-rust-android.sh` | Cargo NDK build 4 ABI, đặt `.so` vào `jniLibs` | Business logic |
| `.github/workflows/build.yml` | Pipeline push main → Rust/JNI 4 ABI → signed Release APK → GitHub Pages | Nghiệp vụ app |
| `gradle/` / `build.gradle.kts` / `settings.gradle.kts` | Gradle wrapper, catalog, module/config | Logic ngày/tuần |
| `docs/ADDING_SCHOOL.md` | Các bước thêm school adapter và migration dữ liệu | Tắt giới hạn cách ly |
| `tkb-release.keystore.b64` | Material liên quan chữ ký bản phát hành: **nhạy cảm** | Không đọc/in/dán nội dung ra câu trả lời |

## 2. Định tuyến tác vụ: yêu cầu → file → test

| Yêu cầu người dùng | Bắt đầu ở | Kiểm tra kéo theo |
| --- | --- | --- |
| Cuộn đến ngày nào thì thanh tuần chọn ngày đó, kéo qua ranh giới tuần, đổi tuần | `ui/TimetableScreen.kt` (`TimetableScreen`, state/gesture/scroll), `ui/WeekDatePicker.kt` | `TimetableSwipeTest.kt`, `WeekDatePickerTest.kt`; kéo ở mép >144dp, thả tay xác nhận; kéo ngược hủy; kiểm thử tay cả đầu/cuối tuần và danh sách rỗng |
| Sửa màn đầu không hiện lịch, lag khi mở, chuyển tab mới hiện | `ui/TimetableScreen.kt` (`TimetableViewModel`, `cachedTimetable`, `timetable StateFlow`), `data/AppDatabase.kt` | Mất mạng, lần mở đầu, cold start, cache cũ, quay lại tab |
| Sửa lỗi đồng bộ và hộp thoại trạng thái | `ui/TimetableScreen.kt` (ViewModel), `ui/TimetableSyncDialog.kt`, `ui/MainScreen.kt`, `schools/tnut/TnutRepository.kt` | Auto/manual sync hiển thị Loading/Success/Failure; cảnh báo lịch thi; giữ cache SQLite và lần login đầu đã sửa |\n| Sửa login / HTTP 401 / refresh token | `schools/tnut/TnutApiClient.kt`, `TnutSchoolProvider.kt`, `data/AuthStore.kt`, `ui/LoginScreen.kt` | `tests/test_auth_refresh.py`; 401 thật và logical 401, token rotate, offline |
| API trả lịch sai/thi thiếu/trùng/trang tiếp theo | `schools/tnut/TnutApi.kt`, `TnutRepository.kt`, `rust-core/src/portal.rs`, `rust/RustPortalCore.kt` | Rust unit tests, `RustPortalModelsTest.kt`, model/request tests, cache lỗi |
| Tối ưu JSON/JNI/CPU khi load lịch | `rust-core/src/portal.rs`, `rust-core/src/android.rs`, `rust/RustPortalCore.kt` | Kiểm tra định dạng `TKB1`, 4 ABI, APK/JNI và so sánh output trước/sau |
| Sửa lưu ghi chú, offline, DB migration | `data/AppDatabase.kt`, `schools/tnut/TnutRepository.kt` | `tests/test_data_safety.py` và dữ liệu giả lập upgrade v1→v4 |
| Thay logic ngày, giờ thi, hiển thị tuần | `rust-core/src/lib.rs`, `rust/RustScheduleCore.kt`, `ui/WeekDatePicker.kt` | `RustScheduleCoreTest.kt`, `WeekDatePickerTest.kt`, `cargo test` |
| Đổi theme/card/Glass hoặc màn hình cài đặt | `ui/`, `ui/glass/`, `ui/theme/`, `res/` | Compose tương ứng; UI không làm thay cache/API |
| Thông báo nhắc hôm nay/ngày mai | `notifications/ScheduleReminders.kt`, `data/AuthStore.kt`, `ui/SettingsScreen.kt` | `ScheduleRemindersTest.kt`, permission, reboot/timezone |
| Xem điểm, GPA, bảng điểm học kỳ | `grades/`, `ui/GradesScreen.kt`, `ui/MainScreen.kt`, `schools/tnut/TnutApi.kt` | Parse JSON bảng điểm, điểm thành phần, cache offline |
| Widget không cập nhật/chuyển ngày sai | `widget/TimetableWidgetProvider.kt`, `res/layout/`, `res/xml/` | Test widget trên máy, không phụ thuộc màn Compose |
| Cập nhật APK lỗi, sai chữ ký hoặc download | `update/`, `.github/workflows/build.yml`, `app/build.gradle.kts` | Kiểm tra `update.json`, checksum, APK signing/upgrade |
| Hỗ trợ trường mới | `schools/SchoolProvider.kt`, `SchoolRegistry.kt`, `docs/ADDING_SCHOOL.md` | Phải tách cache/token theo trường + tài khoản, migration, test offline |
| Build không có `libtkb_core.so` | `scripts/build-rust-android.sh`, `app/build.gradle.kts`, `rust-core/src/android.rs` | 4 ABI, `verifyRustNativeLibraries`, R8/JNI |

## 3. Luồng dữ liệu và ranh giới thay đổi

### A. Khởi động, đọc cache, vẽ màn hình

`MainActivity.onCreate` → `AuthStore` và `AppDatabase.get` → `SchoolSession` → `TimetableViewModel` → snapshot Rust/TKB1T bất đồng bộ → `TimetableScreen`. HTTP client khởi tạo theo nhu cầu. Lịch nhắc đã bật được khôi phục sau khung hình đầu.

- ViewModel chờ đọc cache đầu tiên rồi mới bắt đầu đồng bộ lịch. Snapshot nhiều kỳ ghép tuần theo ngày và giữ nguyên occurrence ID của buổi học.
- Timeline dùng dữ liệu đã chuẩn bị trong ViewModel trên `Dispatchers.Default`. Thay đổi ngày được chọn và ghi chú dùng lại timeline đã dựng.
- Khi sửa scroll/chọn ngày phải đồng bộ tuần, ngày đang chọn, vị trí list và `WeekDatePicker`. Kiểm thử hai mép tuần, danh sách rỗng và chuyển tháng.
- Lịch thi có snapshot riêng. Khi tắt hiển thị trên trang chủ, Cài đặt đọc số lượng và chỉ tải từng dòng khi mở hộp thoại.

### B. Login và refresh

`LoginViewModel` → `SchoolSession.login` (`TnutSchoolProvider`) → `TnutApi` / `TnutApiClient` → `AuthStore`. Request sau dùng interceptor và authenticator; có xử lý **HTTP 401 thật** lẫn **HTTP 200 chứa logical 401**. Refresh có khóa để tránh đồng thời refresh sai, có đường fallback login bằng credentials đang lưu. Giữ nguyên logic hạn chế retry và không làm mất token cũ khi response thiếu refresh token mới.

### C. Đồng bộ lịch học/lịch thi

- Portal có thể tái sử dụng `id_tkb` cho nhiều buổi. Rust tạo occurrence ID từ (học kỳ, ID portal, ngày chuẩn hóa, tiết bắt đầu) trước khi encode TKB1T. Trường DB/wire `idTkb` giữ tên nhưng chứa occurrence ID; UI dùng `LessonEntity.occurrenceId` cho key và ghi chú. Migration v4→v5 diễn ra atomically trong `Database::initialize`, ánh xạ ghi chú vào đúng dòng v4 còn tồn tại, giữ ghi chú orphan trong namespace `legacy:v4:`, không fan-out. Không hỗ trợ downgrade APK v4; cần đồng bộ lại để lấy những buổi đã bị ghi đè. Kiểm thử cùng raw ID khác ngày/tiết/kỳ, đồng bộ hai lần, migration notes và rollback.

- `TnutRepository.refreshSemesterCatalog` đọc `sch/w-locdshockytkbuser` theo trang. Rust chuẩn hóa mốc học kỳ theo ngày Việt Nam qua TKB1K. Bỏ các kỳ đã kết thúc theo mốc đã xác minh khỏi request portal. Chế độ Tất cả vẫn hiển thị sự kiện tương lai của kỳ cũ nếu cache còn giữ.
- `TimetableViewModel` chờ đọc cache rồi chạy hai lịch độc lập. `AutoSyncSchedule` giữ nhịp lịch học từ 06:30 Việt Nam và nhịp lịch thi 24 giờ. Lần đăng nhập đầu tự tải ngay. Tự thử lại sau 5, 15, 30 phút trong lifecycle RESUMED. Trong cùng phiên, chỉ thử lại học kỳ và loại lịch thi còn lỗi khi đã xác định được chúng. Nút đồng bộ thủ công chạy cả hai nhánh.
- Nhánh lịch học gửi bytes TNUT qua `TnutRepository.refreshTimetable` và Rust SQLite. Kỳ hiện tại được xử lý trước để điền bảng tiết dùng chung. Phản hồi lịch học rỗng hoặc không hợp lệ giữ cache. Chỉ dọn các hàng quá ngày của kỳ cũ khi catalog đầy đủ, xác minh được kỳ hiện tại và có buổi học hiện tại hợp lệ.
- Nhánh lịch thi qua `TnutRepository.fetchAndSaveExams` kiểm tra đủ trang trước khi đưa lô TKB1E vào Rust và commit từng loại giữa/cuối kỳ. Trang lỗi hoặc phản hồi rỗng giữ cache. Lỗi một loại giữ dữ liệu đã commit của loại còn lại.
- `database/schedule_diff.rs` so sánh dữ liệu trước và sau trong giao dịch SQLite. Các JNI `*WithChangesNative` trả cờ mới, đổi, hủy sau commit. Các JNI cũ tiếp tục trả các giá trị trước đây. Không gửi thông báo thay đổi lịch; giữ hợp đồng JNI và cờ thay đổi để bảo toàn tương thích. Ghi chú vẫn độc lập với giao dịch thay buổi học.
- `NextLessonWidgetProvider` là widget tùy chọn bên cạnh widget ngày cũ. Widget lấy tiết sắp tới từ cache Rust theo giờ Việt Nam và làm mới qua báo thức Android khi đến giờ tiết. `ExamCountdown` dùng cùng mốc giờ Việt Nam, bỏ qua lịch thi hoãn và cập nhật ở hàng đang hiển thị.

### D. JNI và định dạng nhị phân

- `rust-core/src/android.rs` phải export tên JNI khớp 100% với `RustPortalCore.kt` và `RustScheduleCore.kt`.
- `RustPortalCore.kt` giải mã nhị phân `TKB1` từ Rust (`portal.rs`), **không** tự ý khôi phục tuyến Kotlin DTO → JSON → JNI → JSON → Kotlin.
- Nếu thay cấu trúc record, trường, thứ tự hoặc version của `TKB1`: cập nhật encoder Rust, decoder Kotlin, test fixture và kiểm tra thực tế trên Android.
- Các bridge Kotlin tải `libtkb_core.so`. `TKB1L` chuyển token từ phản hồi đăng nhập/refresh sang AuthStore. `TKB1A` chuyển tên và dữ liệu ảnh. `TKB1P` chuyển manifest khớp `update.json` do CI phát hành.
- Chạm lại tab TKB gọi `requestReturnToToday` và đưa danh sách về ngày hôm nay ngay lập tức; không animate cuộn qua các ngày trung gian.
- Kiểm tra symbol JNI và R8 keep rules trong `app/proguard-rules.pro` nếu rename class/method.

Khi đồng bộ lịch học, repository chuyển bytes TNUT thẳng vào `RustCacheStore`.
Rust kiểm tra payload rồi thực hiện transaction SQLite và chỉ báo thành công khi
commit xong. Các trang lịch thi ở dạng TKB1E đến khi Rust kiểm tra cả lô, loại trùng và commit theo từng loại thi. Lỗi giữa chừng hoặc lịch thi rỗng giữ cache cũ. Timeline dùng `TKB1Y` để nhận chỉ số nguồn, ngày và giờ hiển thị theo một lô. Rust quyết định bước chuyển tuần, điều kiện tự đồng bộ và nội dung kết quả đồng bộ cho ViewModel.

Khi khởi động, đợi đọc cache trước khi quyết định tự đồng bộ. Trong lúc chờ, giữ lịch nhìn thấy được hoặc hiện chỉ báo tải khi chưa có lịch. Khi sửa JNI, kiểm tra cả symbol có sẵn và symbol thêm mới trên bốn ABI. Chỉ dọn fixture lịch thi cũ khi chưa có dấu hiệu cache đã được đồng bộ từ portal.

## 4. Kiểm tra trước khi commit và push

Từ root repository:

```bash
cargo clippy --manifest-path rust-core/Cargo.toml --all-targets -- -D warnings

# Cần Android SDK/NDK + cargo-ndk, biên dịch native trước khi build APK:
bash scripts/build-rust-android.sh
gradle assembleRelease   # Gradle 9.4.1, cùng phiên bản CI
```

- Khi sửa Rust / binary `TKB1` / ABI: chạy `cargo clippy`, Android build và kiểm tra native trên thiết bị/emulator nếu có.
- Khi sửa Release/update: đối chiếu APK signing, checksum và update metadata; không thay khóa ký.
- `build.yml` chạy tay hoặc marker CI đã cấu hình; push docs/source thông thường không build. Checkbox Release chọn kênh Release, mặc định Dev. Giữ URL Release cũ, Dev nằm dưới `dev/`; không xóa kênh kia khi deploy Pages. Auto-check chỉ Release, tối đa một lần mỗi 24 giờ theo lần thử. Chạm/giữ thông tin phiên bản lần lượt kiểm tra Release/Dev. Không coi commit tài liệu là bản release đã xác minh.
- Trước khi build Release, ghi nội dung ngắn bằng tiếng Việt vào `CHANGELOG.md` dưới tiêu đề `## 1.0.<số lượt chạy>R`. Script phát hành lấy đúng mục theo versionName cho hộp thoại cập nhật. Nếu thiếu mục hoặc build Dev, script dùng tiêu đề commit.

## 5. Format kết quả bắt buộc khi AI sửa code

Khi kết thúc một thay đổi, báo cáo ngắn gọn:

1. **Mục tiêu** và điểm gây lỗi (nếu tìm được, phân biệt với giả thuyết).
2. **File thay đổi** và lý do, kèm ảnh hưởng Kotlin ↔ Rust ↔ SQLite.
3. **Bất biến đã giữ**: data/offline, token, JNI/ABI, giao diện (nếu liên quan).
4. **Test/build đã thực sự chạy** cùng kết quả; nếu chưa chạy phải nói rõ.
5. **Commit/branch/Actions** nếu đã thực hiện; tuyệt đối không bịa URL, trạng thái pass, số run.

Không tạo PR, chạy release thủ công, xóa workflow, đổi application ID, đổi DB schema, thay cấu trúc UI hoặc khởi tạo project mới **nếu yêu cầu hiện tại không đòi hỏi**. Không tự ý đưa thêm thư viện, dịch vụ trung gian hay dữ liệu mẫu giả vào Room.

## 6. Tài liệu đi kèm

- [README.md](README.md): giới thiệu, thư mục, lệnh build, đường tải APK.
- [rust-core/README.md](rust-core/README.md): phạm vi Rust migration, giao thức gọi native và giới hạn.
- [docs/ADDING_SCHOOL.md](docs/ADDING_SCHOOL.md): cách thêm trường; vấn đề cách ly cache và migration.

## 7. Ôn tập trắc nghiệm (mô-đun độc lập)

- Cài đặt → Công cụ `ui/MainScreen.kt` mở màn `ui/QuizScreen.kt`; khi thoát không làm mới/recreate `TimetableViewModel`.
- `quiz/QuizImporter.kt` đọc tệp qua Android Storage Access Framework, chuyển trực tiếp bytes thô cho Rust đối với toàn bộ định dạng DOCX/PDF/TXT/JSON mà không qua thư viện trung gian Java.
- Parser câu hỏi và SQLite thuần Rust: `rust-core/src/quiz.rs` đảm nhiệm trích xuất văn bản PDF bằng `pdf-extract` (hỗ trợ đầy đủ Adobe CMap/CID/font matrix và tiếng Việt có dấu), giải nén DOCX ZIP, lọc chữ đỏ, phân tách lựa chọn, định dạng nhị phân `TKB1Q`/`TKB1D`, và CRUD cơ sở dữ liệu `quiz.db` qua `rusqlite`.
- JNI bridge: `rust/RustQuizCore.kt` và các entry JNI trong `rust-core/src/android.rs`. Được bảo vệ bởi R8 `-keep class com.sv.tnu.rust.RustQuizCore { *; }`.
- `quiz/QuizStorage.kt` chuyển toàn bộ thao tác sang Rust, tạo/quản lý SQLite `quiz.db` riêng, **không thay đổi** `tkb.db` hoặc migration của lịch học; không mở đồng thời bằng SQLite Android và Rust; không gửi bài lên máy chủ.
- Hai cờ câu khó và câu đánh dấu lưu trong bảng bổ sung `quiz_question_flags`. Các bộ lọc sai/khó/đánh dấu lấy danh sách câu từ Rust bằng TKB1J. Thi thử đếm ngược bằng đồng hồ monotonic Android, giữ bài trong ViewModel khi xoay màn hình và tách đáp án khỏi `quiz_progress`.
- Sau khi sửa, test Rust `cargo test --locked --manifest-path rust-core/Cargo.toml`, `cargo clippy`, build Release 4 ABI, so sánh APK size với baseline và thử DOCX chữ đỏ/PDF chữ/PDF scan/TXT/JSON trên thiết bị Android.


### Parser DOCX nhiều dòng

- Từ `quiz.rs`, phân tách các đoạn có nhiều lựa chọn `a.`–`d.` trong cùng một paragraph và gán màu theo **vùng ký tự của từng run**; không đánh dấu đỏ cho cả paragraph có các lựa chọn khác màu.
- Đối với OOXML `w:numPr`, bản nhập tái tạo nhãn `a.` cho các đoạn Word dùng automatic numbering thay vì `w:t`.
- Rust `quiz.rs` chấp nhận `a.` đứng riêng rồi các dòng code, `a` đơn lẻ, câu thiếu dấu sau chỉ số, câu `491.` không có tiền tố Câu, và lựa chọn B trước A. Giữ nguyên ngắt dòng code C++; không được loại bỏ câu chỉ vì nhãn nằm trên đoạn khác.
- Hồi quy bằng tài liệu Tin học kỹ thuật có 500 câu và định dạng kết hợp: kiểm tra 500 câu, 4 lựa chọn mỗi câu, 2 câu thiếu đáp án màu đỏ và 2 câu nhiều lựa chọn màu đỏ theo nguồn; không commit tài liệu riêng của người dùng vào repo.

- `ui/StudentInfoScreen.kt` đọc hồ sơ từ TimetableViewModel, TnutRepository và Rust TKB1I (dkmh/w-locsinhvieninfo). Chỉ lưu hồ sơ đúng MSSV vào AuthStore mã hóa. GPA và tín chỉ theo dõi GradeRepository.cachedTranscript dùng chung ngoài pager.

- Điều hướng trong `MainScreen.kt` dùng HorizontalPager giữa Thông tin, Thời khóa biểu và Cài đặt. Vuốt ngang trên nội dung chuyển tối đa một trang, không chiếm hai cạnh Android Back. Tắt vuốt khi mở Xem điểm, Ôn tập hoặc bàn phím. Giữ thanh Liquid Glass ngoài pager và giữ cuộn dọc, vuốt lịch tháng. Ba tab chính dùng chung StudentHeader ngoài pager. Chỉ biểu tượng xuất lịch hoặc quay lại co và mờ theo tiến độ vuốt.

- Các hàng Tiện ích/Cài đặt dùng card riêng, bố cục một dòng và `heightIn(min = 56.dp)`; giữ thông tin bên phải và tránh cắt mất nội dung.

- Expressive experimental UI: `SettingsScreen.kt` dùng Compose TimePickerDialog + thanh chọn Sáng/Tối loại trừ nhau, `QuizScreen.kt` giữ thẻ Import đề gốc (đã gỡ SplitButton trùng chức năng). Điều hướng tab và chiều cao hàng Cài đặt không thay đổi.
