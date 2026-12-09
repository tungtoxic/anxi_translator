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

# Kết quả P2 — Clean Screen Capture

**Gate P2 PASS trên Pixel 8 chạy cửa sổ riêng.** Kiểm thử ngày 08–09/12/2026 trên Android 17, SDK 37.2, x86_64 và page size 16384 byte. ADB xác nhận Anxi UID `10231` và fixture UID `10232`.

## Bằng chứng

- Android ghi nhận `RECORD_CONTENT_TASK` với target `com.anxitranslator.vn.overlayfixture`. Khi inline hiện trên ảnh thiết bị [trước](evidence/p2/portrait/device-before.png) và [sau](evidence/p2/portrait/device-after.png), `WindowManager` báo `Surface: shown=true` và alpha `0.62`.
- Ba PNG portrait [190](evidence/p2/portrait/frame-190.png), [191](evidence/p2/portrait/frame-191.png), [192](evidence/p2/portrait/frame-192.png) lấy trực tiếp từ `ImageReader`. Cả ba có dòng **ORIGINAL ENGLISH SOURCE** và tick nguồn **150 → 151 → 152**. Marker **ANXI_OVERLAY_739**, ô tím, chữ **BẮT ĐẦU** và menu AX chỉ hiện trên thiết bị. [Metadata portrait](evidence/p2/portrait/metadata.json)
- Metadata ghi yêu cầu sau frame 189. ID, timestamp ảnh và timestamp monotonic của cả ba frame đều tăng. Bộ xuất giữ cùng token của cửa sổ inline suốt lúc lấy mẫu và bỏ lượt lưu nếu token, geometry hoặc target thay đổi. Trong phiên này, chạm qua chữ BẮT ĐẦU làm START tăng **0 → 1**.
- Sau khi xoay, VirtualDisplay trong phiên thứ hai giữ ID Android `2` và đổi từ `1080×2400` sang `2400×1080`, rotation `270°`, geometry revision `5` lúc xuất. [Ảnh thiết bị landscape](evidence/p2/landscape/device-visible.png), [frame 142](evidence/p2/landscape/frame-142.png), [frame 143](evidence/p2/landscape/frame-143.png), [frame 144](evidence/p2/landscape/frame-144.png) và [metadata](evidence/p2/landscape/metadata.json).
- Ca ROI portrait xác định vùng frame `[156, 869, 1080, 1992]` từ các marker fixture và viewport đo trên màn hình. [PNG crop ROI](evidence/p2/roi/roi.png) và [metadata ROI](evidence/p2/roi/metadata.json).

## Build và công cụ kiểm chứng

| Lệnh | Kết quả |
| --- | --- |
| `dart format lib` và `dart format test/capture_bridge_test.dart` | PASS |
| `flutter analyze` | PASS, `No issues found!` |
| `flutter test` | PASS, 6 ca Flutter, gồm 3 ca cầu nối P2 |
| `.\android\gradlew.bat -p android :app:testDebugUnitTest` | PASS, 4 ca Kotlin về stride, hiệu chuẩn, ROI và marker. JUnit 4.13.2 (EPL 1.0) chỉ dùng trong test. |
| `flutter build apk --debug` | PASS, APK tại `build/app/outputs/flutter-apk/app-debug.apk` |
| `.\android\gradlew.bat -p android :p1_fixture:assembleDebug` | PASS, APK tại `build/p1_fixture/outputs/apk/debug/p1_fixture-debug.apk` |
| `adb install -r` trên hai APK, Anxi trước fixture | PASS, Android chấp nhận quyền chữ ký của fixture. SHA-256 APK Anxi cài trên Pixel 8 khớp APK build cục bộ. |
| `adb shell dumpsys media_projection`, `activity services`, `window windows` và `display` | Đối chiếu target, service, alpha, VirtualDisplay và cleanup trên emulator. |
| `adb exec-out run-as com.anxitranslator.vn.anxi_translator cat files/p2-evidence/<thư-mục>/<file>` | Lấy PNG và metadata do app xuất. `adb exec-out screencap -p` chỉ dùng làm ảnh đối chiếu màn hình thật. |

## Ma trận P2 trên Pixel 8

| Ca thử | Trạng thái | Kết quả |
| --- | --- | --- |
| P2-01 · Hủy consent | PASS | Người dùng bấm Cancel. Flutter báo **Consent · Đã hủy** và `dumpsys` không có projection hay service. |
| P2-02 · Đồng ý và chọn một app | PASS | Chọn **Share one app → Anxi P1 Fixture**. Android báo `RECORD_CONTENT_TASK` cho đúng UID fixture. |
| P2-03 · Foreground service và thông báo | PASS | Service capture chạy với type `0x20`. Sau khi cấp quyền thông báo, thấy **Dừng chụp** và nút dừng hoạt động. Capture cũng đã hoạt động ở phiên trước khi cấp quyền thông báo. |
| P2-04 · Frame và stride | PASS | PNG thật và metadata hợp lệ ở cả hai hướng. Pixel stride 4, row stride 4320 và 9600 byte. Nhánh padding được kiểm tra thêm trong unit test. |
| P2-05 · Frame sạch và mới khi marker hiện | PASS | Ba PNG portrait giữ chữ nguồn, loại marker, chữ dịch mẫu và menu AX. Cửa sổ inline còn hiển thị ở hai đầu lượt xuất. |
| P2-06 · Frame liên tiếp khi fixture đổi nội dung | PASS | Frame 190–192 ghi tick 150–152 và timestamp tăng. |
| P2-07 · Tách ứng dụng khác | PASS | Đưa Pixel Launcher lên foreground. Phiên projection vẫn chỉ nhắm task fixture và overlay bị dọn khỏi Launcher. |
| P2-08 · Portrait mapping | PASS | Safe viewport màn hình `[0, 132, 1080, 2337]` được hiệu chuẩn thành viewport frame xấp xỉ `[0, 132, 1080, 2338]` theo bốn marker. |
| P2-09 · Landscape resize và mapping | PASS | Cùng VirtualDisplay ID 2 đổi kích thước. Frame 142–144 giữ đúng chữ nguồn, geometry và marker góc. |
| P2-10 · Crop và bỏ ROI cũ | PASS | PNG crop còn chữ nguồn trong ROI pixel đã ghi. Sau khi xoay, vùng trước đó bị bỏ và cần chọn lại. |
| P2-11 · Visibility và stale overlay | PASS | Flutter báo **Nội dung đã ẩn** khi fixture ở nền. Launcher không có window Anxi. Quay lại fixture, bubble xuất hiện theo geometry mới. |
| P2-12 · Stop từ Flutter, AX và thông báo | PASS | Kiểm tra cả ba đường trong phiên riêng. Sau mỗi lần dừng, projection là `null`, service và overlay đã dọn, số VirtualDisplay của Anxi bằng 0. |
| P2-13a · Android thu hồi projection | PASS | Người dùng dùng chip đỏ **Stop sharing**. Flutter báo `CAPTURE_REVOKED` và `dumpsys` xác nhận đã dọn projection, service và VirtualDisplay. Android ghi cảnh báo dừng lại một projection đã dừng. |
| P2-13b · Thu hồi quyền overlay | PASS | Capture và overlay đều đang ở foreground service trước khi tắt quyền. Sau khi người dùng tắt, ADB báo `SYSTEM_ALERT_WINDOW: deny`, projection `null` và VirtualDisplay 0. Flutter báo `OVERLAY_PERMISSION_DENIED`. |
| P2-14 · Khóa màn hình | PASS | Dùng nút Power khi VirtualDisplay 7 đang chạy. ADB báo `mWakefulness=Asleep`, projection `null` và không còn service hay display ảo. Khi bật máy và mở Anxi, capture vẫn dừng. Android trả `CAPTURE_REVOKED`. |
| P2-15 · Consent mới sau khi dừng | PASS | Sau Stop và khi mở app lại sau khi emulator khởi động, Android yêu cầu hộp thoại mới. Quan sát các phiên độc lập với VirtualDisplay ID 2–7 trên cùng lượt boot. |
| P2-16 · Mười vòng Start/Stop | PASS | Đủ 10 phiên có consent thật trong cùng lượt boot, VirtualDisplay ID 2–11. Sau mỗi lần dừng, ADB xác nhận không còn projection, CaptureService, display ảo hoặc window P1. Bốn vòng cuối chạy liên tiếp và kết thúc với `resources=0`. |
| P2-17 · Nội dung được bảo vệ | PASS | Bật **Secure ON** trong fixture, Android báo `SECURE` trên window. Anxi gỡ overlay và không xuất thêm file. Sau đó đã trả fixture về **Secure OFF**. |
| P2-18 · Hồi quy P0/P1 | PASS | Widget test P0/P1 qua. Bản P2 chạy overlay P1 trước consent, giữ thao tác bubble/selector/inline và START xuyên overlay trên fixture trong lúc chụp. |

Kiểm tra bổ sung vòng đời **PASS**. `adb shell am start -W -f 0x10008000 -n com.anxitranslator.vn.anxi_translator/.MainActivity` tạo Activity mới với cùng PID 2229 và giữ nguyên VirtualDisplay 13. Sau `adb shell cmd activity stop-app com.anxitranslator.vn.anxi_translator`, PID cũ biến mất, projection là `null` và VirtualDisplay Anxi bằng 0. Mở app lại báo **Capture · Đã dừng** và **Consent · Chưa yêu cầu**. [Cách Android kiểm thử thao tác dừng từ Task Manager](https://developer.android.com/develop/background-work/services/fgs/handle-user-stopping)

## Hạn chế và cách chạy lại

- Chưa có thiết bị Android 14 QPR2+ hoặc máy Android 17 arm64 trong phiên kiểm tra. Cả hai **UNVERIFIED**.
- PoC hiệu chuẩn overlay qua fixture ký cùng khóa debug và dữ liệu marker đã biết. Thiết bị hoặc app khác cần kiểm chứng độc lập. Split-screen, freeform, PiP và external display nằm ngoài phạm vi hiệu chuẩn này.
- Sau khi cấp lại quyền overlay, lỗi quyền của lần dừng trước có thể còn hiện trên mục P1 tới lúc **Start Overlay**. Trạng thái quyền bên trên đã cập nhật đúng và Android vẫn cho phép chạy phiên mới.
- Bộ chọn Android được giữ nguyên. Nếu chọn toàn màn hình, kết quả đó chỉ dùng để chẩn đoán và chưa được thử trong lượt này. P2 chỉ lưu PNG khi bấm **Lưu mẫu P2** và chỉ với fixture nhận diện được.
- Cách tái hiện từ Android Studio nằm trong [README](../README.md#kiểm-thử-clean-screen-capture-p2). [Yêu cầu MediaProjection của Android](https://developer.android.com/media/grow/media-projection)

# Kết quả P3 — Visual Tracking

**Trạng thái gate: FAIL.** Lát dọc chạy qua MediaProjection thật và cho thấy đoạn dịch di chuyển trên fixture độc lập. Khi benchmark ở 320 px/s, sai số theo thời điểm cập nhật vẫn vượt mục tiêu 12 px. Việc mở rộng sang chuyển động hai trục và zoom phụ thuộc vào việc giải quyết sai số khi cuộn dọc.

## Xem lại bằng chứng P2

Các tick 150, 151 và 152 hiển thị trực tiếp trên fixture. Marker xám do fixture vẽ mã hóa `32 + (frameTick % 8) * 24`. `FixtureProbe` giải mã trường `fixtureTick` thành 6, 7 và 0. Hai dãy số mô tả cùng ba frame. Các PNG và metadata P2 vẫn nguyên bản.

P2 dùng broadcast được bảo vệ bằng quyền chữ ký để lấy safe viewport thật, rotation và density. Bốn marker trong ảnh giúp suy ra safe viewport của capture và kiểm tra tỷ lệ khung. P3 dùng lại phép hiệu chuẩn này và thêm bộ neo khởi tạo cho fixture thử nghiệm. Tọa độ mỗi lần vẽ được lưu riêng trong app fixture. Dải nhị phân ở cuối trang mã hóa số lần fixture vẽ để công cụ benchmark ghép đúng frame với CSV. Mã này nằm ngoài các patch chữ và tracker không dùng nó để chọn vị trí hoặc tìm lại đoạn.

## Triển khai và kiểm thử tự động

| Thành phần | Thay đổi |
| --- | --- |
| Capture Engine, CaptureSession, FrameGeometry | Lấy frame gốc RGBA bằng ImageReader, đọc luma theo hàng đúng stride, giảm mẫu 2×, giữ tối đa một frame chờ xử lý. Vòng đời vẫn theo MediaProjection và foreground service P2. |
| VerticalTracker, TrackingPipeline | So khớp mẫu độ sáng bằng sai khác tuyệt đối của điểm mực và nền. Tìm quanh vị trí dự đoán và mở rộng dọc khi mất dấu. Từ chối hai đỉnh gần điểm nhau ở vị trí khác nhau. Mỗi block có ID và trạng thái riêng. Kết quả gắn frame, session, generation và geometry revision. |
| OverlayController, OverlayService, TrackingOverlayView | Dùng một window inline với `FLAG_NOT_TOUCHABLE` và alpha 0,62 trên Pixel 8. Tọa độ đi từ frame CV về capture, viewport vật lý và gốc window; canvas clip theo viewport và ROI nếu có. Tiêu đề đứng yên được xử lý riêng. |
| NovelActivity, manifest fixture | Trang truyện mẫu có tiêu đề, đoạn văn, text lặp, cuộn tay, fling và nút benchmark. Fixture ghi tọa độ theo lần vẽ trên đồng hồ monotonic. |
| NativeBridge, diagnostics Flutter | Start/Stop Tracking PoC và trạng thái, FPS, thời gian xử lý, revision, số block đang bám, tìm lại và mất. Frame ở trong Kotlin. |
| tools/p3_benchmark.py | Ghép hai CSV theo timestamp và theo số lần vẽ nếu có, rồi tính phân vị và độ phủ. Chạy bằng Python 3 với thư viện chuẩn. |

Ứng dụng dùng Dart, Kotlin, Java và Android API có sẵn. Không phát sinh SDK, OpenCV, dependency hoặc thư viện native mới. Kiểm thử Kotlin dùng JUnit 4.13.2 đã có. Lát dọc đối chiếu hai cách đọc ảnh cùng thuật toán so khớp. Cách đọc từng pixel trên `ByteBuffer` làm nghẽn khâu chuẩn bị. Đọc theo hàng giảm được thời gian đó. Phase correlation và Lucas–Kanade chưa được chạy trong PoC này.

| Lệnh | Kết quả |
| --- | --- |
| `dart format` trên 4 file Dart | PASS |
| `flutter analyze` | PASS, không có vấn đề |
| `flutter test` | PASS, 6 ca Flutter |
| `.androidgradlew.bat -p android :app:testDebugUnitTest :p1_fixture:assembleDebug` | PASS, 9 ca Kotlin và APK fixture. Gradle còn cảnh báo cấu hình đã deprecated có từ trước. |
| `flutter build apk --debug` | PASS, APK Anxi |
| `flutter devices` và cài hai APK qua ADB | PASS, Pixel 8 standalone, Android 17 SDK 37.2 x86_64, page size 16.384 byte |

Unit test gồm dịch dọc và đổi chiều, tiêu đề cố định, mất rồi tìm lại bằng hình ảnh, hai peak trùng nhau và phép đổi hệ tọa độ. Các ca capture kiểm tra stride, đọc luma theo hàng, marker và hiệu chuẩn. APK Anxi nằm ở `build/app/outputs/flutter-apk/app-debug.apk`. APK fixture nằm ở `build/p1_fixture/outputs/apk/debug/p1_fixture-debug.apk`.

## Benchmark Pixel 8

Frame gốc 1080×2400 px, CV ở 540×1200 px. Fixture chạy một chuỗi 11,6 giây. Lượt đầu vừa đo vừa ghi MP4 chỉ báo khoảng 1–2 cập nhật/s và thiếu dữ liệu cuộn vừa. Lượt đọc ảnh theo hàng được đo riêng với screenrecord tắt. Video của bản tối ưu được ghi ở lượt khác.

| Pha | Capture / Tracking (Hz) | Độ phủ đoạn khả kiến từ 40% | Sai số tại timestamp ImageReader p50 / p95 / max (px) | Sai số tại Canvas draw p95 (px) | Capture→update p50 / p95 (ms) | Capture→Canvas draw p95 (ms) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Đứng yên 2 s | 29,58 / 11,94 | 96/96 | 0 / 0 / 0 | 0 | 26,89 / 62,08 | 76,90 |
| Chậm 90 px/s × 3 s | 35,07 / 11,80 | 131/132 | 6,62 / 9,65 / 13,25 | 13,51 | 28,02 / 55,81 | 69,31 |
| Vừa 320 px/s × 1,25 s | 34,30 / 12,05 | 36/36 | 22,77 / 28,79 / 30,79 | 48,38 | 27,00 / 62,95 | 76,40 |
| Ngược 200 px/s × 3,35 s | 31,71 / 11,97 | 124/125 | 16,27 / 28,01 / 28,67 | 38,35 | 32,63 / 72,66 | 89,69 |
| Đứng yên lại 2 s | 29,63 / 10,97 | 84/84 | 0 / 0 / 0 | 0 | 30,68 / 66,68 | 92,28 |

Độ phủ tính trên tất cả mẫu đoạn đã seed đủ khả kiến tại mốc đo. CSV còn đếm phần khả kiến dưới 40%, mẫu mất dấu và lần vẽ đoạn nằm ngoài màn. Lượt tối ưu ghi 136 cập nhật, 100% mẫu tiêu đề ổn định và 0 đoạn đã rời hẳn viewport còn vẽ trong bài đo. Một mẫu cuộn chậm đang tìm lại và một mẫu cuộn ngược ở trạng thái LOST. Không phát hiện sai lệch trên 60 px trong mẫu các đoạn đủ khả kiến được vẽ. Thao tác fling bằng chuột riêng tạo một nhịp dịch trễ thấy rõ trước khi gỡ các đoạn đã rời viewport.

Khâu giảm mẫu p95 là 9,67 ms và thuật toán p95 là 14,40 ms cho đoạn cuộn vừa. Có 24 frame đọc được bỏ theo nhịp xử lý và 0 lần thay frame chờ trong đoạn cuộn vừa. Capture Hz đếm frame đã acquire, không đo các frame bị loại bên trong Android trước khi app nhận. Canvas draw là callback ghi lệnh vẽ. Độ trễ hiển thị vật lý chưa được đo. Snapshot ADB của bản tối ưu ghi Anxi CPU 70,3% theo thang `top` và PSS khoảng 217,7 MiB; fixture CPU 29,6%. Đây là một snapshot ngoài lượt benchmark chính. Pin, nhiệt và hiệu năng máy thật vẫn UNVERIFIED.

Bằng chứng [lượt đầu có quay màn hình](evidence/p3/pixel8-vertical/summary.json), [CSV và toàn bộ phân vị lượt tối ưu](evidence/p3/pixel8-vertical-optimized/summary.json), [video cuộn](evidence/p3/pixel8-vertical-optimized/scroll.mp4), [frame ImageReader khi có overlay](evidence/p3/pixel8-vertical-optimized/overlay-active-input.png), [màn hình có overlay](evidence/p3/pixel8-vertical-optimized/overlay-screen.png), [ảnh sau thao tác xuyên lớp](evidence/p3/pixel8-vertical-optimized/after-touch-through.png) và [dumpsys sau Stop](evidence/p3/pixel8-vertical-optimized/cleanup.txt). Theo ngưỡng màu của probe, frame ImageReader có 0 pixel marker magenta, so với 480 pixel trên ảnh màn hình thiết bị.

## Đối chiếu theo đúng frame fixture sau khi khởi động lại Pixel 8

Android từng báo System UI không phản hồi tại app picker. `dumpsys activity lastanr` ghi gesture monitor edge-swipe chờ 15.001 ms. Lần khởi động lại standalone không dùng snapshot đã cho phép chạy tiếp. Lượt đầu sau khởi động chỉ có CaptureService. Tracker vẫn trả 47/47 dự đoán cuộn vừa với sai số p95 1,23 px trên đúng frame fixture. Lượt đó ghi 0 mẫu overlay được vẽ và chỉ dùng để đánh giá khâu so khớp. [CSV và kết quả lượt chỉ có tracker](evidence/p3/pixel8-frame-aligned/summary.json)

Sau khi nối **Start Tracking PoC** với tự khởi động OverlayService sau consent, kiểm tra lại với cả hai service và capture sạch. Fixture có thể cấp lại neo ban đầu khi trở về đầu trang sau resize hoặc tạm mất hiển thị. Tracker vẫn chỉ lấy một bộ neo cho hình học hiện hành và tự ước lượng vị trí từ pixel.

| Pha | Capture / Tracking (Hz) | Mẫu vẽ / đủ khả kiến | Sai số đúng frame p95 (px) | Sai số tại timestamp capture p95 (px) | Sai số tại Canvas draw p95 (px) | Capture→update p95 (ms) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Đứng yên | 58,64 / 14,93 | 116/116 | 0 | 0 | 0 | 37,51 |
| Chậm | 58,92 / 15,07 | 168/169 | 1,46 | 5,88 | 8,85 | 37,12 |
| Vừa | 59,04 / 14,98 | 47/47 | 1,14 | 13,80 | 26,64 | 36,21 |
| Ngược | 59,68 / 15,00 | 154/156 | 1,60 | 10,96 | 17,63 | 33,86 |
| Đứng yên lại | 59,63 / 14,91 | 116/116 | 0 | 0 | 0 | 26,87 |

Ở 320 px/s, sai số p50/p95/max trên đúng frame là 0,66/1,14/1,18 px. Sai số tại Canvas draw là 22,11/26,64/26,64 px. Từ lúc fixture vẽ đến timestamp ImageReader là 38,20/42,53 ms (p50/p95), và từ timestamp ImageReader đến Canvas draw là 29,96/46,84 ms. Không cộng các phân vị độc lập. Khâu copy luma p95 6,02 ms, thuật toán p95 20,50 ms. Có 50 frame đã acquire được bỏ theo nhịp xử lý và 0 lần thay frame chờ ở pha vừa. Hai lần đoạn cũ quay vào viewport ở pha ngược được vẽ lại sau 50,87–66,86 ms theo các mẫu được ghi. Có 601/604 mẫu đoạn đủ khả kiến được vẽ trên cả lượt. Snapshot tải ADB ngoài chuỗi benchmark ghi Anxi CPU 46,4% và PSS khoảng 176,6 MiB. Số đo Canvas chưa xác định thời điểm trình bày vật lý.

Kết quả cho thấy độ trễ của chuỗi lấy ảnh và cập nhật overlay là nút thắt khi chữ di chuyển. Gate cuộn vừa vẫn FAIL ở ngưỡng 12 px tại thời điểm cập nhật. Cần đo và giảm độ tuổi của frame tại bước hiển thị trước khi mở rộng sang hai trục hay zoom. [CSV và toàn bộ số đo](evidence/p3/pixel8-frame-aligned-overlay/summary.json), [frame capture sạch](evidence/p3/pixel8-frame-aligned-overlay/overlay-active-input.png), [overlay đang hiện](evidence/p3/pixel8-frame-aligned-overlay/overlay-screen.png), [ROI](evidence/p3/pixel8-frame-aligned-overlay/roi.png), [landscape](evidence/p3/pixel8-frame-aligned-overlay/landscape-cleared.png), [portrait sau tái khởi tạo](evidence/p3/pixel8-frame-aligned-overlay/portrait-recovered.png), [cleanup](evidence/p3/pixel8-frame-aligned-overlay/cleanup.txt).

## Ma trận P3

| Ca | Trạng thái | Bằng chứng |
| --- | --- | --- |
| P3-01 · Frame capture sạch | PASS | Android ghi `RECORD_CONTENT_TASK` cho đúng fixture. PNG 1080×2400 còn chữ gốc khi marker overlay hiện trên màn hình. |
| P3-02 · Đứng yên | PASS | p95 0 px, 96/96 mẫu đoạn được vẽ. |
| P3-03 · Cuộn chậm | PASS | 90 px/s, 131/132 mẫu đoạn khả kiến được vẽ, p95 9,65 px ở timestamp ImageReader. |
| P3-04 · Cuộn vừa | FAIL | Các đoạn đã dịch di chuyển ở 320 px/s. Lượt cuối p95 13,80 px tại timestamp ImageReader và 26,64 px tại Canvas draw. |
| P3-05 · Cuộn ngược | PASS | Đổi chiều thực, 124/125 mẫu đủ khả kiến được vẽ. p95 theo timestamp ImageReader 28,01 px. |
| P3-06 · Cuộn nhanh, fling | FAIL | Kéo thật qua overlay làm fixture fling. Có lệch rõ tại ảnh ngay sau thao tác. Chưa có benchmark tốc độ nhanh định lượng. |
| P3-07 · Ngang | UNVERIFIED | Chưa triển khai tìm dịch chuyển ngang. |
| P3-08 · X/Y đồng thời | UNVERIFIED | Chưa triển khai tìm theo hai trục. |
| P3-09 · Zoom in | UNVERIFIED | Tracker chưa ước lượng scale. |
| P3-10 · Zoom out | UNVERIFIED | Tracker chưa ước lượng scale. |
| P3-11 · Tiêu đề cố định | PASS | Tiêu đề được vẽ trên mọi frame báo cáo của lượt tối ưu. Tâm sai lệch 0 px trong bài đo khi các đoạn thân bài dịch chuyển. |
| P3-12 · Clip ROI | PASS | Kéo ROI cắt ngang hai đoạn văn. Chỉ phần bản dịch giao với hình chữ nhật còn vẽ. |
| P3-13 · Rời viewport | PASS | 0 mẫu offscreen vẫn vẽ trong benchmark. Sau fling chỉ còn bản dịch tiêu đề khi các đoạn đã biết đều rời viewport. |
| P3-14 · Text trùng | UNVERIFIED | Unit test hai peak trùng PASS. Hai đoạn lặp trên fixture chưa được seed và thử hoán đổi ID trên thiết bị. |
| P3-15 · Mất và tìm lại | PASS | Unit test qua. Hai lần reentry trong pha ngược hiện lại trong khoảng 50,87–66,86 ms theo mẫu, với patch đã biết. |
| P3-16 · Reflow và thay trang | UNVERIFIED | Chưa có scenario font reflow hoặc thay trang trong fixture và chưa kiểm thử chính sách invalidation cho hai ca này. |
| P3-17 · Xoay và geometry | PASS | Sang landscape, capture đổi 2400×1080 và gỡ overlay tracking cũ. Về portrait, revision 2→10 trong cùng phiên, khởi tạo lại và bỏ ROI cũ. Fixture hiện chỉ có seed đủ block ở portrait. |
| P3-18 · Touch-through | PASS | Kéo trên vùng bản dịch làm **Cuộn tay** tăng 0→1 và cuộn app nguồn. Window báo `NOT_TOUCHABLE` và alpha 0,62, ngưỡng hệ thống 0,80. |
| P3-19 · Hiệu năng và độ chính xác | FAIL | Đã đo FPS, độ phủ, xử lý, latency, CPU và PSS. Mốc 120 ms capture→update đạt trong lượt đo chính. Mốc 12 px khi cuộn vừa chưa đạt. |
| P3-20 · Stop, cleanup và hồi quy P0–P2 | UNVERIFIED | Stop Overlay từ Flutter và Dừng từ AX đã dọn service, projection, display ảo, window và thread theo dõi. Bộ test tự động PASS. Chưa chạy lại toàn bộ ma trận thủ công P0–P2 trên APK P3. |

Mapping tổng quát với ứng dụng đọc thông thường chưa được chứng minh vì PoC dùng hiệu chuẩn fixture với quyền chữ ký. Smoke test trên app đọc thường, Android 14 QPR2+ và Android arm64 thật là UNVERIFIED. Cách tái hiện ở [README](../README.md#kiểm-thử-visual-tracking-p3).
