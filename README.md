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

## Kiểm thử Clean Screen Capture P2

1. Mở Pixel 8 ở cửa sổ riêng. Trong Android Studio, dùng cấu hình **Flutter Debug** chạy Anxi lên thiết bị đó. Build fixture bằng task `:p1_fixture:assembleDebug` rồi cài APK từ `build/p1_fixture/outputs/apk/debug/p1_fixture-debug.apk`. Cài Anxi trước fixture để Android nhận quyền chữ ký mà fixture dùng để gửi tọa độ kiểm thử.
2. Cấp quyền lớp phủ trong Settings nếu cần. Trên màn chẩn đoán, bấm **Start Overlay**. Ở phần P2, bấm **Cho phép thông báo Capture** nếu muốn thử nút dừng trên thông báo.
3. Bấm **Start Capture**. Trong hộp thoại Android, chọn **Share one app → Next → Anxi P1 Fixture**. Khi fixture hiện lên, mở **AX → Inline giả lập**. Marker **ANXI_OVERLAY_739** xuất hiện trên lớp phủ phía trên chữ **ORIGINAL ENGLISH SOURCE**.
4. Chạm **BẮT ĐẦU** để đối chiếu bộ đếm `START` của fixture. Giữ lớp inline đang hiển thị và chọn **AX → Lưu mẫu P2**. Anxi lấy ba frame mới có tick khác nhau từ `ImageReader` rồi lưu PNG và metadata vào vùng dữ liệu riêng của bản debug. Lặp lại sau khi chọn ROI để xuất thêm `roi.png`.
5. Muốn đọc bằng chứng trên máy phát triển, dùng `adb shell run-as com.anxitranslator.vn.anxi_translator ls files/p2-evidence` để tìm thư mục phiên. Đọc metadata bằng `adb shell run-as com.anxitranslator.vn.anxi_translator cat files/p2-evidence/<thư-mục>/metadata.json`. Để chép PNG, chạy trong **Command Prompt** hoặc **PowerShell 7.4 trở lên** để giữ nguyên dữ liệu nhị phân.

   ```powershell
   adb exec-out run-as com.anxitranslator.vn.anxi_translator cat files/p2-evidence/<thư-mục>/<frame>.png > frame-from-imagereader.png
   ```

6. Đối chiếu PNG với màn hình fixture. PNG phải còn chữ tiếng Anh và tick, còn marker chỉ hiện trên màn hình thiết bị trong lúc lấy mẫu. Xoay Pixel 8 để kiểm tra frame mới, revision và việc bỏ ROI cũ. Nhấn Home rồi quay lại fixture để xem overlay ẩn và xuất hiện lại theo nội dung đang chia sẻ.
7. Các ca dừng dùng **Stop Capture** trong Flutter, **Dừng** trong AX, **Dừng chụp** trên thông báo hoặc nút dừng chia sẻ của Android. Sau mỗi ca, đối chiếu `adb shell dumpsys media_projection`, `adb shell dumpsys activity services com.anxitranslator.vn.anxi_translator` và `adb shell dumpsys display`. Lần Start kế tiếp phải mở hộp thoại xin quyền mới.

P2 chỉ lưu ảnh khi bạn chọn **Lưu mẫu P2** trên fixture đã nhận diện. Để thử nội dung được bảo vệ, bật **Secure ON** ngay trong fixture và kiểm tra rằng Anxi dừng hiển thị overlay và không xuất thêm ảnh. Kết quả và bằng chứng của từng ca nằm trong [POC_RESULTS.md](docs/POC_RESULTS.md#kết-quả-p2--clean-screen-capture).
