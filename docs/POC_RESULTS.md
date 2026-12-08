# Kết quả P0 — Project Initialization

Ngày kiểm tra 08/12/2026. **Gate P0 đạt trên Pixel 8 Emulator.**

## Môi trường

- Giữ project Flutter hiện có và namespace `com.anxitranslator.vn.anxi_translator`. Flutter stable 3.47.6, Dart 3.13.5, JBR 21.0.10 của Android Studio và Android SDK tại `D:\AndroiCODE`.
- Gradle 9.3.1, Android Gradle Plugin 9.1.0 và Kotlin 2.4.0 theo cấu hình project. APK dùng `minSdk 34`, `compileSdk 36` và `targetSdk 36`.
- Pixel 8 x86_64 dùng system image Android 17, `sdk=37`, `sdk_full=37.2` và `PAGE_SIZE=16384`. Phiên kiểm thử chạy headless, dùng AVD ở chế độ read-only với cờ cấp 2 GB RAM.

## Kết quả

| Kiểm tra | Kết quả | Bằng chứng |
| --- | --- | --- |
| `flutter doctor -v` | PASS cho Android | Toolchain và giấy phép Android hợp lệ. Doctor cảnh báo Visual Studio thiếu thành phần build Windows desktop. |
| Build trước khi sửa | PASS | `flutter build apk --debug` tạo APK từ scaffold gốc. |
| `dart format` và `flutter analyze` | PASS | Bốn file Dart đúng format. Analyzer báo `No issues found!`. |
| `flutter test` | PASS | Hai widget test qua, bao gồm đọc snapshot, nhận event, bỏ event cũ, hủy đăng ký và thử lại sau lỗi. Native payload trong widget test được mô phỏng. |
| `flutter build apk --debug` | PASS | Tạo `build/app/outputs/flutter-apk/app-debug.apk`. `aapt dump badging` xác nhận application ID và `minSdk 34`. `zipalign -c -P 16 4` trả mã 0. |
| `flutter devices` và cài/chạy bằng ADB | PASS | Flutter liệt kê `emulator-5554`. ADB báo `Success` khi cài và `Status: ok` khi mở Activity. |
| `flutter run` trên Pixel 8 | PASS | Chạy lại với `--no-resident --use-application-binary=build/app/outputs/flutter-apk/app-debug.apk` và thoát với mã 0. |
| MethodChannel | PASS | Giá trị từ `Build.VERSION` hiện thành **Android 17 (API 37)**, khớp `adb shell getprop`. `getState` đọc trạng thái Activity hiện tại. |
| EventChannel | PASS | Màn hình hiện **Activity đang hoạt động** và **Sự kiện Android #1**. Sau khi nhấn Home, launcher trở thành Activity foreground. Khi đưa cùng task lên lại, màn hình hiện **Activity đang hoạt động** và **Sự kiện Android #3**. |
| Cài/chạy trên Android API 34 hoặc thiết bị thật arm64 | UNVERIFIED | APK có thư viện arm64-v8a. Bằng chứng chạy thực tế của P0 hiện dùng Pixel 8 Emulator x86_64. |

Màn chẩn đoán dùng `screen_translator/native` cho `getCapabilities` và `getState`. Kênh `screen_translator/events` gửi snapshot đầu tiên khi Flutter đăng ký và cập nhật trạng thái Activity khi pause/resume.

Các bước lặp lại trên Android Studio nằm trong [README](../README.md).

# Kết quả P1 — Overlay Proof of Concept

**Gate P1 PASS trên Pixel 8 chạy cửa sổ riêng.** Tất cả ca trong ma trận P1 đã được kiểm chứng trên cấu hình này. P0 đã được người dùng xác nhận ở commit `ec968cd`.

## Cấu hình P1

- Bản debug dùng foreground service `specialUse` cho lớp phủ do người dùng khởi động. Service sở hữu window độc lập với Flutter Activity. Dừng từ Flutter, bubble hoặc thông báo foreground khi thông báo được hiển thị. [Loại foreground service trên Android](https://developer.android.com/develop/background-work/services/fgs/service-types#special-use)
- Inline là một Canvas tĩnh với chữ mẫu **BẮT ĐẦU**. Alpha kết hợp tại điểm chạm xuyên bằng alpha của cửa sổ inline duy nhất. Mức tối đa được đọc bằng `InputManager.getMaximumObscuringOpacityForTouch()`. Bubble, selector và panel nhận touch bên trong kích thước của chúng. [Quy tắc che phủ và chuyển touch của Android](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_NOT_TOUCHABLE)
- Selector trả ROI dạng `left/top/right/bottom` trong khoảng 0–1 theo vùng màn hình khả dụng sau khi trừ thanh hệ thống và phần khuyết. Sau khi thay đổi cấu hình hiển thị, cần chọn lại vùng.
- Màn hình cấp quyền là Settings của Android. Trên Android 14+, người dùng chọn ứng dụng trong danh sách rồi bật quyền ở màn hình chi tiết. [Hành vi của ACTION_MANAGE_OVERLAY_PERMISSION](https://developer.android.com/about/versions/11/privacy/permissions)

## Build và kiểm thử tự động

| Lệnh | Kết quả |
| --- | --- |
| `dart format --output=none --set-exit-if-changed lib test` | PASS, kiểm tra lại 6 file Dart. |
| `flutter analyze --no-pub` | PASS khi kiểm tra lại, analyzer báo `No issues found!`. |
| `flutter test --no-pub` | PASS khi chạy lại cả 3 widget test. Bao gồm trạng thái native giả lập, quyền bị từ chối, cập nhật quyền/ROI, alpha và các lệnh Start/Stop. |
| `flutter build apk --debug` | PASS, `build/app/outputs/flutter-apk/app-debug.apk` |
| `gradlew.bat -p android :p1_fixture:assembleDebug` | PASS, `build/p1_fixture/outputs/apk/debug/p1_fixture-debug.apk` |

## Ma trận Pixel 8

Ngày 08/12/2026, kiểm thử hai APK trên Pixel 8 chạy cửa sổ riêng, Android 17 (system image 37.2), x86_64, page size 16 KB. Trong phiên này, ADB ghi nhận Anxi dùng UID `10231` và fixture dùng UID `10232`. Flutter hiển thị alpha inline `0.62`, alpha kết hợp `0.62` và ngưỡng hệ thống `0.80`. `dumpsys window` xác nhận cửa sổ inline có `alpha=0.62` và `Surface: shown=true`.

Trong lượt kiểm thử ban đầu, lần Start đầu trả lỗi do Service tạo window context từ context chưa gắn display. Sau khi gắn context với display mặc định và cài lại APK, `dumpsys` xác nhận foreground service `types=0x40000000` và một cửa sổ `Anxi P1 Bubble`. Lượt kiểm thử ngày 08/12 tiếp tục từ bản sửa này.

| Ca thử | Trạng thái | Bằng chứng hoặc thao tác cần kiểm chứng |
| --- | --- | --- |
| P1-01 · Chạm BẮT ĐẦU trên nút START | PASS | Fixture nhận chạm tại chữ BẮT ĐẦU và bộ đếm START tăng 0 → 1 trong khi inline vẫn hiện. |
| P1-02 · Swipe và cuộn theo hai trục | PASS | Cả hai swipe bắt đầu trong inline. Swipe dọc cho Y 0 → −642. Swipe ngang cho X 0 → −829. Swipe 0 → 2. |
| P1-03a · Long press | PASS | Người dùng giữ chuột trong nền inline, tránh nút START. Bộ đếm Long tăng 0 → 4 khi lớp inline vẫn hiển thị. |
| P1-03b · Pinch zoom | PASS | Khi inline vẫn hiển thị, người dùng thực hiện pinch trên emulator. Pinch 0 → 3 và Zoom 1.00× → 3.44×. |
| P1-04 · Kéo và mở menu bubble | PASS | Kéo AX từ bên phải sang bên trái trên fixture. Menu mở ở vị trí mới và điều khiển được selector và floating window. |
| P1-05 · Selector Confirm và Cancel | PASS | Confirm tạo ROI `0.14, 0.32 → 0.85, 0.68`. Cancel giữ ROI đó. Selector biến mất ở cả hai nhánh và START lần lượt tăng 1 → 2 → 3. |
| P1-06 · Kéo, resize, cuộn, thu gọn và đóng panel | PASS | Kéo và resize thay đổi vị trí và kích thước. Cuộn trong panel đến đoạn mẫu 10, trong khi Swipe của fixture giữ ở 2. Thu gọn, mở lại và đóng thành công. Chạm ngoài panel tăng START 3 → 4. |
| P1-07a · Start service và tạo bubble | PASS | `dumpsys` báo `isForeground=true`, `startForegroundCount=1` và đúng một cửa sổ bubble sau khi cài bản sửa. |
| P1-07b · Start/Stop lặp và cleanup service | PASS | Hai lượt Stop trong Flutter dọn hết cửa sổ và service. Hai lần nhấn Start liên tiếp chỉ tạo một bubble và một service. `cmd activity stop-app` cũng dọn hết. Mở lại Anxi thấy overlay đã dừng. |
| P1-08 · Home, mở app khác, quay lại Flutter | PASS | Bubble và inline vẫn hiện khi nhấn Home và mở fixture. Khi trở lại Flutter, cùng service vẫn chạy và ROI hiển thị đúng. |
| P1-09a · Quyền chưa cấp | PASS | Start báo Android chưa cấp quyền. Overlay vẫn ở trạng thái đã dừng. Nút cài đặt mở danh sách Display over other apps, trong đó Anxi hiện Not allowed. |
| P1-09b · Cấp quyền và quay lại Flutter | PASS | Người dùng bật quyền trong Settings. Flutter hiện Quyền lớp phủ đã cấp và ADB đọc `SYSTEM_ALERT_WINDOW: allow`. |
| P1-09c · Thu hồi quyền khi overlay đang chạy | PASS | Trước khi thu hồi, bubble và inline còn tồn tại và service ở foreground. Người dùng tắt quyền trong Settings. ADB xác nhận `SYSTEM_ALERT_WINDOW: deny`, không còn cửa sổ hoặc service. Flutter hiển thị **Chưa cấp quyền lớp phủ**, **Overlay · Đã dừng** và alpha `0.00`. |
| P1-10 · Touch-through ngoài fixture | PASS | Vuốt từ bên trong lớp inline trên Pixel Launcher mở màn hình All apps của launcher. |
| P1-11 · Logcat | PASS | Trong các ca đã chạy, không thấy untrusted touch hoặc app crash. Lệnh dừng Anxi bằng hệ thống sinh cảnh báo đóng input channel và `DeadObjectException` của WindowManager khi tiến trình đã thoát. Không còn service hoặc cửa sổ sau ca này. |

Quy trình và chỉ số mong đợi nằm trong [hướng dẫn Android Studio](../README.md#kiểm-thử-lớp-phủ-p1-trong-android-studio). Android hoặc ứng dụng nền có thể hạn chế overlay và từ chối touch bị che.

Phiên Pixel 8 nhúng trong Android Studio từng báo `Surface: shown=false` với cùng APK dù service và cửa sổ đã được tạo. Cửa sổ riêng hiển thị overlay trong lượt kiểm thử trên. Nguyên nhân khác biệt giữa hai phiên vẫn chưa được xác định.
