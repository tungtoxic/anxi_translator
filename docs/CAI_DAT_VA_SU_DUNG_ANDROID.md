# Anxi Translator · Đóng gói, cài đặt và sử dụng trên Android

## 1. Điện thoại Android 17 có chạy được không?

**Có thể cài APK ARM64 lên điện thoại Android 17 có ABI `arm64-v8a`.** APK hiện tại yêu cầu Android 14 trở lên (`minSdk 34`), với `targetSdk 36`. Để dịch được, điện thoại cần cấp quyền hiển thị lớp phủ, cho phép chia sẻ một ứng dụng và kết nối tới backend Gemini. **Chép và cài APK chỉ hoàn thành phần cài app.**

| Hạng mục | Trạng thái |
| --- | --- |
| Đóng gói APK ARM64 | **PASS**. Đã kiểm tra ABI `arm64-v8a`, chữ ký APK v2 và căn chỉnh gói 16 KB. |
| Dịch nội dung thật trên Android 17 | **PASS** trên Pixel 8 Emulator x86_64 qua Chrome, ML Kit và Gemini thật. |
| Chạy đầu cuối trên điện thoại ARM64 thật | **Chưa kiểm chứng**. Làm bài thử ở mục 8 trên chính máy dự định dùng để demo. |
| Samsung A31 đang chạy Android 12 | Phiên bản Android nằm dưới yêu cầu của APK. |

**Thử lần đầu:** chạy backend trên laptop, cài APK ARM64 và giữ điện thoại cắm USB qua `adb reverse`. **Dùng khi rút cáp:** cấu hình địa chỉ backend HTTPS mà điện thoại truy cập được. [Kết quả kiểm thử](POC_RESULTS.md) · [Android MediaProjection](https://developer.android.com/media/grow/media-projection)

## 2. Chuẩn bị

| Cần chuẩn bị | Chi tiết |
| --- | --- |
| Điện thoại | Android 17, ABI `arm64-v8a`, mở được Chrome. Chuẩn bị cáp USB truyền dữ liệu nếu dùng backend laptop. |
| Laptop Windows | PowerShell, Android SDK Platform-Tools, Node.js và npm. Backend đã chạy với Node.js 20.20.2 và cần lệnh `node --env-file-if-exists`. Để build lại APK cần thêm Flutter SDK và bộ Android SDK/JDK mà dự án đang dùng. |
| APK cho máy thật | `build/app/outputs/flutter-apk/app-arm64-v8a-debug.apk`. |
| APK cho Pixel 8 Emulator x86_64 | `build/app/outputs/flutter-apk/app-x86_64-debug.apk`. |
| Backend và Gemini API key | Mã nguồn trong `backend/`. API key lưu trên máy chạy backend. |

Flutter quản lý chế độ và giao diện. Kotlin nhận hình ảnh từ Android, nhận diện chữ bằng ML Kit trên máy, theo dõi vị trí và vẽ lớp dịch. Điện thoại gửi **chữ cần dịch và ngữ cảnh** đến backend. Backend gọi Gemini và trả văn bản tiếng Việt. Ảnh màn hình được xử lý cục bộ.

## 3. Đóng gói APK

### 3.1. Dùng APK có sẵn

Mở `D:\University\PRM\anxi_translator\build\app\outputs\flutter-apk` trong File Explorer. Lấy file **`app-arm64-v8a-debug.apk`** nếu thiết bị báo `arm64-v8a`. Nếu đã có APK đúng phiên bản, có thể bỏ qua bước build. Chọn file có tên ABI cụ thể để tránh lấy nhầm `app-debug.apk` từ lượt build trước.

### 3.2. Build lại từ mã nguồn

Mở thư mục gốc `D:\University\PRM\anxi_translator` trong Android Studio, nơi có `pubspec.yaml`. Chạy các lệnh sau trong tab Terminal dùng PowerShell hoặc cửa sổ PowerShell riêng.

~~~powershell
Set-Location 'D:\University\PRM\anxi_translator'
git rev-parse --short HEAD
flutter doctor -v
flutter pub get
flutter analyze
flutter test
flutter build apk --debug --target-platform android-arm64,android-x64 --split-per-abi
Get-ChildItem .\build\app\outputs\flutter-apk\app-*-debug.apk
~~~

Nếu máy báo không nhận `flutter`, kiểm tra cấu hình SDK Flutter trong Android Studio. Trên laptop hiện tại, lệnh đầy đủ là `D:\University\PRM\flutter_windows_3.47.2-stable\flutter\bin\flutter.bat`. Android SDK của laptop là `D:\AndroiCODE`. Trên máy khác, thay các đường dẫn bằng SDK cài trên máy đó.

### 3.3. Kiểm tra file trước khi gửi

~~~powershell
$apk = '.\build\app\outputs\flutter-apk\app-arm64-v8a-debug.apk'
$buildTools = 'D:\AndroiCODE\build-tools\37.0.0'
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'

& "$buildTools\aapt.exe" dump badging $apk |
    Select-String '^package:|^sdkVersion:|^targetSdkVersion:|^native-code:'
& "$buildTools\apksigner.bat" verify --verbose $apk
& "$buildTools\zipalign.exe" -c -P 16 4 $apk
"zipalign exit code: $LASTEXITCODE"
Get-FileHash $apk -Algorithm SHA256
~~~

Kết quả dự kiến gồm package `com.anxitranslator.vn.anxi_translator`, `sdkVersion 34`, `targetSdkVersion 36` và `native-code arm64-v8a`. `apksigner` hiện `Verifies`. `zipalign` trả mã `0` nếu gói APK đạt kiểm tra căn chỉnh 16 KB. Khi chuyển cùng một file giữa hai máy, đối chiếu SHA-256 để xác nhận file nguyên vẹn. Kiểm tra đóng gói 16 KB và chạy trên máy thật là hai bước riêng. [Kiểm tra 16 KB của Android](https://developer.android.com/guide/practices/page-sizes)

### 3.4. Bản demo và bản phát hành

- **Demo nội bộ:** dùng APK debug vừa build. Có thể cài trực tiếp qua ADB hoặc mở file APK trên điện thoại. Bản debug có thể hiện banner **DEBUG**.
- **Phát hành rộng rãi:** cần cấu hình riêng khóa ký release/upload, giữ keystore và mật khẩu ngoài Git, rồi build và test bản đã ký. Gradle của dự án hiện gán khóa debug cho cả build type `release`. Dùng APK được ký phù hợp khi cài trực tiếp. Dùng AAB cho quy trình Google Play. [Đóng gói và ký Android bằng Flutter](https://docs.flutter.dev/deployment/android)

## 4. Chạy backend Gemini trên laptop

Mở **PowerShell 1**.

~~~powershell
Set-Location 'D:\University\PRM\anxi_translator\backend'
node --version
npm.cmd ci
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
notepad .env
~~~

Nếu `.env` đã có key đang hoạt động, giữ nguyên giá trị. Khi cài lần đầu, điền key thật ngay sau dấu `=` ở dòng `GEMINI_API_KEY`. Cấu hình mẫu như sau.

~~~dotenv
GEMINI_API_KEY=
GEMINI_MODEL=gemini-3.5-flash-lite
PORT=8787
HOST=127.0.0.1
~~~

Lưu file, đóng Notepad và chạy lệnh sau trong **PowerShell 1**. Giữ cửa sổ này mở trong suốt phiên demo.

~~~powershell
npm.cmd start
~~~

Mở **PowerShell 2** và kiểm tra server. `/health` kiểm tra tiến trình và việc đã nạp key. `/translate` với câu mẫu kiểm chứng key và model thực sự hoạt động.

~~~powershell
Invoke-RestMethod 'http://127.0.0.1:8787/health' -TimeoutSec 5

$payload = @{
    session = 'manual-install-check'
    blocks = @(@{ id = 'demo-1'; text = 'Alice opened the door and saw a garden.' })
} | ConvertTo-Json -Depth 5

$translateRequest = @{
    Uri = 'http://127.0.0.1:8787/translate'
    Method = 'Post'
    ContentType = 'application/json'
    Body = $payload
    TimeoutSec = 30
}
Invoke-RestMethod @translateRequest | ConvertTo-Json -Depth 5
~~~

Kết quả đúng có `configured: true` và trả `id: demo-1` kèm chữ tiếng Việt. Nếu đổi `.env`, nhấn **Ctrl+C** trong PowerShell 1 và chạy lại `npm.cmd start`. Nếu nhận `EADDRINUSE`, thử gọi `/health` trước vì có thể backend đã chạy. Giữ API key và `backend/.env` trên máy chạy backend. Khi chia sẻ mã nguồn backend, gửi `.env.example` để người khác tự cấu hình key của họ. [Tài liệu Gemini Flash-Lite](https://aistudio.google.com/docs/models/gemini-3.5-flash-lite)

## 5. Cài app và nối điện thoại với backend

### 5.1. Cài qua USB và ADB

1. Trên điện thoại vào **Cài đặt → Giới thiệu điện thoại**. Chạm **Số bản dựng / Build number** 7 lần để hiện **Tùy chọn cho nhà phát triển**. Một số hãng đặt Build number trong **Thông tin phần mềm**.
2. Bật **Gỡ lỗi USB / USB debugging** trong **Tùy chọn cho nhà phát triển**. Cắm điện thoại đang mở khóa vào laptop. Xác nhận hộp thoại tin cậy laptop trên điện thoại.
3. Trong **PowerShell 2**, kiểm tra thiết bị và lấy serial của máy thật.

~~~powershell
Set-Location 'D:\University\PRM\anxi_translator'
$adb = 'D:\AndroiCODE\platform-tools\adb.exe'
& $adb devices -l
~~~

Khi thấy điện thoại có trạng thái `device`, thay giá trị `$serial` rồi kiểm tra phiên bản Android, ABI và cài APK. Chỉ chạy lệnh cài APK ARM64 sau khi dòng ABI có `arm64-v8a`.

~~~powershell
$serial = 'THAY_BANG_SERIAL_DIEN_THOAI'
& $adb -s $serial shell getprop ro.product.model
& $adb -s $serial shell getprop ro.build.version.release
& $adb -s $serial shell getprop ro.build.version.sdk
& $adb -s $serial shell getprop ro.product.cpu.abilist
& $adb -s $serial install -r '.\build\app\outputs\flutter-apk\app-arm64-v8a-debug.apk'
~~~

ADB phải báo `Success`. Mở **Anxi Translator** từ danh sách ứng dụng. `-r` dùng để cài đè bản có cùng chữ ký và giữ dữ liệu ứng dụng. Dùng serial của điện thoại kể cả khi Pixel 8 Emulator đang chạy cùng lúc. [Kết nối máy thật trong Android Studio](https://developer.android.com/studio/run/device) · [ADB và xác nhận RSA](https://developer.android.com/tools/adb)

### 5.2. Cài bằng cách mở file APK trên điện thoại

Chép file APK ARM64 vào **Downloads** hoặc tải từ một nơi chia sẻ nội bộ, rồi mở file bằng trình quản lý tệp. Nếu Android yêu cầu quyền **Cài ứng dụng không rõ nguồn gốc**, chỉ cấp quyền cho ứng dụng mở file APK mà bạn tin cậy. Kiểm tra tên **Anxi Translator**, cài xong có thể tắt lại quyền cài từ nguồn đó. Nếu điện thoại do tổ chức quản lý chặn sideload, dùng kênh cài đặt được quản trị viên cho phép.

Cài xong, chọn cách kết nối ở mục 5.3 hoặc 5.4. Chỉ mở APK sẽ chưa kết nối được Gemini.

### 5.3. Backend laptop qua USB dùng `adb reverse`

Giữ backend chạy với `HOST=127.0.0.1`. Trong **PowerShell 2**, chạy:

~~~powershell
& $adb -s $serial reverse tcp:8787 tcp:8787
& $adb -s $serial reverse --list
~~~

Hai cổng cùng là 8787. Lệnh tạo đường hầm từ cổng 8787 của điện thoại tới cổng 8787 trên laptop. Duy trì cáp, kết nối ADB và tiến trình backend. Sau khi rút cắm lại cáp, khởi động lại điện thoại hoặc ADB, chạy lại lệnh và kiểm tra mapping.

Trên điện thoại mở **Anxi → Cài đặt → Địa chỉ backend**, nhập `http://127.0.0.1:8787`, bấm **Lưu cài đặt**. Tại Home, bấm biểu tượng **Kiểm tra backend**. Dấu hiệu đúng là **Backend đã cấu hình Gemini**. Chỉ nhập địa chỉ gốc. Anxi tự thêm `/health` và `/translate`.

### 5.4. Dùng khi rút cáp hoặc gửi APK cho người khác

Chạy backend ở một máy chủ mà điện thoại truy cập được qua **HTTPS** với chứng chỉ tin cậy. Có thể dùng máy chủ trong mạng riêng/VPN của nhóm. Khi cấu hình mạng máy chủ, bảo đảm điện thoại gọi được `GET /health` và `POST /translate` qua HTTPS. Kiểm tra từ thiết bị, rồi nhập địa chỉ gốc HTTPS trong **Địa chỉ backend**.

Backend demo có giới hạn số yêu cầu và cache trong bộ nhớ. Endpoint dịch hiện chưa có cơ chế đăng nhập riêng, và app chưa có ô nhập token xác thực. Giới hạn người có thể truy cập ở lớp mạng, đặc biệt nếu backend dùng API key của nhóm.

- `127.0.0.1` trên điện thoại là chính điện thoại. Dùng với laptop thì cần tunnel ADB ở mục 5.3.
- `10.0.2.2` là địa chỉ host dùng trong Android Emulator, dành cho ca thử emulator.
- Địa chỉ LAN dạng `http://192.168.x.x:8787` dùng HTTP thông thường nằm ngoài danh sách HTTP cho phép trong Anxi. Với kết nối máy thật không cắm cáp, dùng HTTPS có chứng chỉ hợp lệ. [Cấu hình mạng trong app](../android/app/src/main/res/xml/translation_network.xml)

## 6. Sử dụng Anxi trên điện thoại

### 6.1. Mở phiên dịch

1. Mở **Chrome** và đi đến trang tiếng Anh công khai có vài đoạn dễ đọc. Thử lần đầu ở chế độ dọc với Chrome chiếm toàn màn hình.
2. Mở **Anxi Translator**. Ở **Quyền lớp phủ**, bấm **Cấp quyền**, chọn Anxi Translator và bật **Cho phép hiển thị trên ứng dụng khác**. Quay lại Anxi để kiểm tra hiện **Đã cấp**.
3. Bấm **Kiểm tra backend**, chọn chế độ dịch và kiểu hiển thị. Lần đầu có thể chọn **Trực tiếp + Cửa sổ nổi** để kiểm tra bản dịch dễ nhất.
4. Bấm **Bắt đầu dịch**. Trong hộp thoại Android, chọn **Share one app / Chia sẻ một ứng dụng → Next / Tiếp → Chrome**. Android yêu cầu xác nhận ở mỗi phiên chia sẻ. Khi Chrome được chia sẻ, bong bóng **AX** xuất hiện. [Quyền chia sẻ màn hình Android](https://developer.android.com/media/grow/media-projection)

### 6.2. Chọn chế độ dịch

| Muốn làm gì | Chọn tại Home | Thao tác trong Chrome |
| --- | --- | --- |
| Dịch chữ đang thấy trong ứng dụng chia sẻ | **Toàn màn hình** | Mở **AX → Dịch ngay**. Khi cuộn đến nội dung mới, bấm lại để dịch nội dung mới. |
| Dịch một khung chữ khi cần | **Vùng chọn**, tắt **Tự dịch trong vùng chọn** | Mở **AX → Chọn vùng**, kéo khung quanh chữ, bấm **Xác nhận**, rồi mở **AX → Dịch ngay**. |
| Tự dịch bên trong khung đã chọn | **Vùng chọn**, bật **Tự dịch trong vùng chọn** | Mở **AX → Chọn vùng**, kéo và xác nhận khung. Khi có chữ mới đi vào khung, Anxi tự nhận diện và dịch. Chọn lại vùng nếu xoay máy hoặc kích thước hiển thị thay đổi. |
| Tự dịch khi đọc và cuộn | **Trực tiếp** | Chờ bản dịch. Khi cuộn sang nội dung mới, Anxi nhận diện lại và gửi tới Gemini theo từng lô. |

### 6.3. Dịch đè lên chữ gốc hoặc đọc trong cửa sổ nổi

- **Trên dòng:** Chọn **Trên dòng** ở Home hoặc **AX → Trên dòng** nếu phiên đang dùng Cửa sổ nổi. Bản dịch xuất hiện tại vị trí chữ gốc. Lớp nền bán trong suốt để vẫn thao tác với ứng dụng nguồn. Chữ gốc có thể còn thấy mờ. Nếu chữ Việt quá dài so với khung ban đầu, Anxi có thể bỏ qua khối và hiện gợi ý chuyển sang Cửa sổ nổi.
- **Cửa sổ nổi:** Chọn **Cửa sổ nổi** ở Home hoặc trong AX. Kéo thanh tiêu đề để di chuyển, kéo tay cầm ở góc để đổi kích thước và cuộn bên trong để xem phần còn lại. Nút **−** thu gọn, **×** đóng. Vùng cửa sổ nhận thao tác riêng. Phần ngoài cửa sổ tiếp tục nhận thao tác trong Chrome.
- **Tiến độ:** AX có thể hiện đang nhận diện chữ, đang dịch hoặc lỗi backend. Với nhiều đoạn, chữ Việt về từng lô. Khi đổi trang, cuộn nhanh hoặc phóng to đột ngột, lớp cũ có thể biến mất trong lúc Anxi tìm lại chữ nguồn. Pinch nhanh vẫn có thể làm mất tracking.

### 6.4. Ngữ cảnh, tạm dừng và kết thúc

Trong **Cài đặt → Ngữ cảnh dịch**, chọn **Lịch sử tự động**, **Thủ công** hoặc **Kết hợp**. Với Thủ công hoặc Kết hợp, có thể nhập tên truyện, xưng hô và thuật ngữ. Nội dung này có thể được gửi cùng chữ cần dịch tới Gemini.

Dùng **AX → Tạm dừng** khi cần, rồi **Tiếp tục** để xử lý lại. Kết thúc phiên bằng **AX → Dừng**, **Dừng dịch** từ Home hoặc điều khiển dừng chia sẻ của Android. Kiểm tra bong bóng AX, cửa sổ dịch và chỉ báo chia sẻ biến mất.

## 7. Xử lý lỗi thường gặp

| Hiện tượng | Thao tác |
| --- | --- |
| `adb devices -l` không thấy điện thoại | Mở khóa máy, kiểm tra USB debugging, dùng cáp dữ liệu hoặc đổi cổng USB. Trên Windows, kiểm tra driver của hãng hoặc công cụ khắc phục kết nối trong Android Studio. |
| `unauthorized` | Xác nhận khóa RSA của laptop trên điện thoại. Nếu hộp thoại chưa hiện, cắm lại cáp khi màn hình đang mở. |
| `more than one device/emulator` | Dùng `-s $serial`. `emulator-5554` thường là AVD, dành cho kiểm thử emulator. |
| `INSTALL_FAILED_NO_MATCHING_ABIS` | Kiểm tra `ro.product.cpu.abilist`. Chọn APK có ABI phù hợp. |
| `INSTALL_FAILED_OLDER_SDK` | Kiểm tra phiên bản Android. APK yêu cầu API 34 trở lên. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | Bản cũ dùng chữ ký khác. Dùng bản cùng khóa ký nếu cần giữ dữ liệu. Chỉ gỡ bản cũ nếu chấp nhận mất thiết lập/dữ liệu của Anxi trên thiết bị. |
| `INSTALL_FAILED_VERSION_DOWNGRADE` | Dùng bản cùng hoặc mới hơn. Nếu tự build để cập nhật, kiểm tra `versionCode` của hai APK và tăng build number phù hợp. |
| Home báo **Không kết nối được backend** | Gọi `/health` trên laptop, kiểm tra backend đang chạy, kiểm tra `reverse --list` và địa chỉ trong Anxi. Với HTTPS, mở `/health` từ trình duyệt trên chính điện thoại. |
| Home báo **Backend hoạt động · thiếu Gemini key** | Kiểm tra file có tên chính xác là `.env`, đã điền key, rồi khởi động lại backend. |
| Backend trả `429`, `502`, `503` hoặc `504` | Thử `/translate` trên laptop. `429` có thể do hạn mức backend hoặc Gemini, `503` là thiếu key, `504` là timeout. Với `502`, kiểm tra Internet của laptop và quyền dùng key/model. |
| Không thấy AX | Kiểm tra quyền lớp phủ và xem Chrome có ở phía trước sau khi xác nhận chia sẻ không. Thử trên một trang văn bản công khai trong Chrome. Một số ứng dụng chặn overlay hoặc bảo vệ nội dung màn hình. |
| Có AX nhưng trang vẫn toàn chữ Anh | Trong chế độ thủ công, bấm **AX → Dịch ngay** và xem thanh trạng thái. Với Vùng chọn, kiểm tra đã xác nhận khung quanh chữ. Với trang chữ quá dày, chuyển **Cửa sổ nổi** để kiểm tra kết quả có về chưa. |
| Chữ không bám khi đổi trang hoặc zoom nhanh | Để trang ổn định để OCR đọc lại. Ở chế độ thủ công, bấm **Dịch ngay** trên nội dung mới. Khi báo lỗi, ghi thiết bị, app nguồn, chế độ và thao tác dẫn đến lỗi. |

Có thể đọc trạng thái khi cắm USB bằng lệnh sau.

~~~powershell
& $adb -s $serial shell dumpsys media_projection
& $adb -s $serial logcat -d -s AnxiProduct AnxiCapture AnxiOverlay AndroidRuntime
~~~

Khi chia sẻ một ứng dụng, `dumpsys` dự kiến có `RECORD_CONTENT_TASK` và package của ứng dụng nguồn. Sau khi dừng và không có ứng dụng khác chia sẻ màn hình, MediaProjection dự kiến trả `null`. Chỉ chia sẻ đoạn log liên quan đến ca thử trên nội dung công khai.

## 8. Bài thử nhanh trên điện thoại Android 17 trước buổi demo

| Bước | Tiêu chí đạt |
| --- | --- |
| 1. Mở APK ARM64 | Home hiển thị, chọn được chế độ và cấp được quyền lớp phủ. |
| 2. Kết nối backend | Câu mẫu ở mục 4 có bản dịch thật. Home báo backend đã cấu hình Gemini. |
| 3. Thử Trực tiếp với Cửa sổ nổi | Chia sẻ Chrome, thấy chữ Việt, cuộn được Chrome bên ngoài cửa sổ. |
| 4. Thử Trên dòng | Dùng một đoạn chữ rộng, bật Trên dòng, thấy chữ Việt xuất hiện đúng vùng chữ gốc và vẫn thao tác được với trang. |
| 5. Thử Toàn màn hình thủ công | Bấm **Dịch ngay**, cuộn sang nội dung mới rồi bấm lại. |
| 6. Thử Vùng chọn | Khoanh một đoạn, kiểm tra thủ công, rồi bật tự dịch và thử đưa đoạn mới vào vùng. |
| 7. Thử dừng | Dừng bằng AX hoặc Home. Lớp dịch, AX và chỉ báo chia sẻ biến mất. |
| 8. Nếu demo không cắm USB | Dùng backend HTTPS, rút cáp, kiểm tra lại trạng thái ở Home rồi dịch một đoạn mới. |

Kịch bản 3–5 phút: thực hiện bước cài và cấp quyền trước, mở Chrome rồi trình diễn **Trực tiếp + Cửa sổ nổi**, chuyển sang **Trên dòng** trên đoạn chữ dễ đọc, sau đó thử một vùng nhỏ và dừng qua AX. Ghi kết quả máy thật riêng theo từng bước.
