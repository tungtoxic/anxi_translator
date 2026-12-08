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

## Kiểm thử lớp phủ P1 trong Android Studio

1. Khởi động Pixel 8 rồi chạy Anxi bằng cấu hình **Flutter Debug**. Trong cửa sổ **Gradle**, chạy task `:p1_fixture:assembleDebug`. Có thể chạy cùng task trong terminal ở thư mục gốc bằng `.\android\gradlew.bat -p android :p1_fixture:assembleDebug` với `JAVA_HOME` trỏ đến JDK của Android Studio.
2. Cài fixture độc lập vào cùng emulator bằng `adb install -r build/p1_fixture/outputs/apk/debug/p1_fixture-debug.apk`. Nếu `adb` chưa có trong PATH, dùng bản ở thư mục `platform-tools` của Android SDK.
3. Trong Anxi, thử **Start Overlay** khi quyền chưa cấp và đọc thông báo. Bấm **Mở cài đặt quyền**, chọn **anxi_translator** trong danh sách của Android, bật **Allow display over other apps**, rồi quay lại. Bấm **Start Overlay**. Bung menu bằng cách chạm bong bóng **AX**.
4. Nhấn Home và mở **Anxi P1 Fixture**. Trong menu **AX**, chọn **Inline giả lập**. Kiểm tra **BẮT ĐẦU** nằm ngay trên nút **START** và chạm vào để xem bộ đếm START tăng. Vuốt dọc, vuốt ngang và nhấn giữ qua phần nền tối bên cạnh nút. Để pinch trên Pixel 8, giữ **Ctrl** trong cửa sổ emulator và kéo hai điểm chạm do emulator hiển thị. Đặt cả hai điểm trong vùng nền tối, tránh nút START. Quan sát **Swipe**, **X**, **Y**, **Long**, **Pinch** và **Zoom**.
5. Kéo bong bóng sang vị trí khác rồi bấm để mở lại menu. Chọn **Chọn vùng**, kéo một hình chữ nhật rồi bấm **Xác nhận**. Mở lại selector và thử **Hủy**. Sau mỗi lần, thao tác lại ngay trên fixture. Quay về Flutter để xem tọa độ vùng chọn chuẩn hóa theo khu vực màn hình trừ thanh hệ thống.
6. Chọn **Cửa sổ nổi**. Kéo trên tiêu đề **Bản dịch mẫu**, đổi cỡ bằng tay cầm góc dưới, cuộn nội dung, thu gọn, mở rộng và đóng. Chạm fixture ngoài panel để đối chiếu bộ đếm. Dừng từ menu **AX** hoặc Flutter và kiểm tra hết cửa sổ. Lặp lại Start/Stop và thử thu hồi quyền trong Settings khi overlay đang chạy.
7. Thử lại inline trên một app khác, ví dụ kéo danh sách ứng dụng của launcher dưới vùng inline. Trong **Logcat**, kiểm tra `InputDispatcher`, `WindowManager`, `AndroidRuntime` và `AnxiOverlay`. Có thể dùng `adb shell dumpsys window windows` để đối chiếu cửa sổ với tiền tố `Anxi P1` và `adb shell dumpsys activity services com.anxitranslator.vn.anxi_translator` để xác nhận dịch vụ dừng.

Inline P1 là bản xem trước tĩnh. Ứng dụng kiểm thử có thể cuộn và zoom bên dưới trong khi lớp phủ giữ nguyên vị trí. Các thao tác của P1 và fixture dùng bản debug.
