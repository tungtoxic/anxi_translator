# Screen Translator

Dự án PRM393 dùng Flutter cho giao diện và trạng thái hiển thị, Kotlin cho tích hợp Android. Tên package Dart là `anxi_translator`. Android application ID là `com.anxitranslator.vn.anxi_translator`. Bản P0 cần Android 14 trở lên (API 34).

## Chạy P0 trong Android Studio

1. Mở thư mục gốc `anxi_translator` bằng **File → Open**. Bật plugin Flutter và Dart rồi trỏ Flutter SDK đến bản đã cài. Dùng JDK đi kèm Android Studio.
2. Mở **Tools → Device Manager** và khởi động **Pixel 8**. Đợi emulator vào màn hình chính.
3. Chọn **Pixel 8** trong danh sách thiết bị. Chọn cấu hình **Flutter** với Dart entrypoint `lib/main.dart`, rồi bấm **Run**. Nếu vừa thay đổi Kotlin, dừng phiên chạy cũ và bấm **Run** lại.
4. Trên màn **Chẩn đoán Android**, đối chiếu dòng Android/API với thiết bị. Có thể đọc trực tiếp bằng `adb shell getprop ro.build.version.release` và `adb shell getprop ro.build.version.sdk`. Flutter hiển thị **Activity đang hoạt động** và **Sự kiện Android #…**.
5. Ghi lại số sự kiện, nhấn **Home**, rồi mở lại ứng dụng bằng **Recents**. Activity hoạt động trở lại và số sự kiện tăng hai nếu hệ thống giữ nguyên Activity.

Chạy từ thư mục gốc để kiểm tra mã và tạo APK debug.

```powershell
flutter doctor -v
flutter analyze
flutter test
flutter build apk --debug
```

APK debug ở `build/app/outputs/flutter-apk/app-debug.apk`. Xem kết quả đo được trong [hồ sơ kiểm thử P0](docs/POC_RESULTS.md).
