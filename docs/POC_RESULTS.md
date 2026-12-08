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
