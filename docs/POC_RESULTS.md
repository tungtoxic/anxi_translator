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

# Kết quả P3.1-R — Bù trễ chuyển động dọc

**Gate cuộn vừa 320 px/s: FAIL.** Chế độ C đạt p95 15,76 / 16,26 / 15,65 px tại Canvas trên ba lượt. Mục tiêu giữ nguyên 12 px. Trong cả ba lượt, 533/533 mẫu đoạn đủ khả kiến ở pha này được vẽ. P3.1-R giữ nguyên các commit `04be8c1`, `368ffa3` và bằng chứng P3.

## Thay đổi triển khai

- `tracking/VerticalMotion.kt` lấy sai phân vị trí trên hai kết quả capture liên tiếp. Bỏ tiêu đề, block mất dấu và block confidence dưới 0,80. Median, ít nhất hai đoạn đồng thuận và ngưỡng sai khác 4 px giới hạn outlier. Dừng, đổi chiều, mất đồng thuận hoặc gián đoạn dài xóa vận tốc cũ. Block vừa tìm lại cần lịch sử quan sát hợp lệ trước khi nhận bù trễ.
- `TrackingPipeline.kt`, `TrackingOverlayView.kt` và cầu nối overlay thêm chế độ A giữ vị trí theo tracker, B dự đoán một lần khi vẽ kết quả mới, C cập nhật dự đoán theo nhịp View qua `postInvalidateOnAnimation`. C dừng yêu cầu khung hình bổ sung khi đứng yên, chạm giới hạn hoặc view bị gỡ. Các chế độ dùng cùng hình thức render, một cửa sổ non-touchable, alpha 0,62 và cache layout có sẵn. Tọa độ dự đoán được clip sau khi dịch chuyển, theo viewport và ROI.
- Ước lượng thời gian tiến tối đa 105 ms và độ dịch tối đa 36 px. Khoản dự phòng producer là hai chu kỳ màn hình, suy ra từ refresh rate. Đây là tham số thử nghiệm, chưa xác minh độ ổn định trên nhiều thiết bị. Khi timestamp ảnh không phù hợp với mốc lấy buffer, predictor dùng mốc lấy buffer và bỏ khoản dự phòng. Ground truth, tốc độ fixture và mã draw-index chỉ đi vào phân tích độc lập.
- `NativeBridge.kt`, `tracking_state.dart` và `tracking_diagnostics.dart` thêm nút luân phiên A/B/C cho bản debug. C được chọn khi khởi động bản debug. Chất lượng so khớp patch, nhịp ImageReader, sở hữu buffer và luật vòng đời CaptureSession vẫn dùng cấu trúc P3.
- `NovelActivity.java` thêm **Variable P3**, một bài riêng tăng tốc, giảm tốc, dừng gấp, đảo chiều rồi dừng lần hai. `tools/p3_latency.py` ghép `ground-truth.csv`, `predictions.csv` và `render.csv`. App ghi telemetry renderer theo lô có hàng đợi giới hạn. Không chạy một lần xử lý ảnh cho mỗi lần vẽ.

## Thiết bị, clock và cách đối chiếu

Pixel 8 standalone, Android 17 SDK 37.2, x86_64, 4 vCPU, trang nhớ 16 KB, capture 1080×2400 ở khoảng 60 Hz. AVD khai báo 4096 MB, dòng lệnh launcher có `-memory 2048`, nhưng `/proc/meminfo` báo MemTotal khoảng 4.006.164 KiB. Windows báo 16.474.168 KiB RAM khả dụng theo cấu hình, với free memory đo ngay sau các lượt khoảng 0,99–2,03 GiB. Không chạy Gradle hay screenrecord trong các chuỗi định lượng. ADB từng mất kết nối với lỗi socket 10013 rồi phục hồi. Chưa xác định quan hệ giữa lỗi ADB, System UI và RAM host.

Fixture, acquire và Canvas lấy `elapsedRealtimeNanos`. `Image.getTimestamp()` phụ thuộc producer. Các cặp trên Pixel 8 cho thứ tự thời gian hợp lý. Ví dụ C lượt 3 có ImageReader→acquire p50/p95/max 4,98/20,43/20,43 ms tại pha vừa. Khoảng fixture→Canvas được tính trực tiếp bằng hiệu giữa Canvas bắt đầu vẽ và timestamp của đúng draw-index trong ảnh, theo từng cặp. Nó gồm tuổi của frame nguồn, cả thời gian giữ frame khi C tiếp tục vẽ giữa hai lượt tracking. Canvas callback chỉ chứng minh thời điểm app phát lệnh vẽ. Trình bày vật lý, Android 14 QPR2+, máy arm64 và độ ổn định của khoản dự phòng trên thiết bị khác đều UNVERIFIED. [Android Image.getTimestamp](https://developer.android.com/reference/android/media/Image#getTimestamp())

## Benchmark thật, 320 px/s

Chuỗi chuẩn dùng 90 px/s, 320 px/s và cuộn ngược 200 px/s như P3. Mỗi hàng là lượt độc lập, tính trên toàn pha vừa kể cả lúc chuyển từ 90 lên 320 px/s. `Giữa cập nhật` là vị trí vẽ gần nhất ở mỗi lần fixture vẽ, gồm cả khung hình đang giữ. Số liệu trong các ô phân vị là **p50 / p95 / max**. Coverage ở bảng đếm đoạn thân bài còn ít nhất 40% và có trên lệnh vẽ ở từng mẫu.

| Lượt | Capture / tracker / Canvas (Hz) | Sai số đúng frame (px) | Sai số tại Canvas (px) | Sai số giữa cập nhật (px) | Capture→update (ms) | Fixture→Canvas theo cặp (ms) | Coverage Canvas |
| --- | --- | --- | --- | --- | --- | --- | --- |
| [A, APK gốc](evidence/p3-1r/a-baseline/tracker-summary.json) | 59,20 / 15,01 / 15,02 | 0,30 / 1,41 / 1,54 | 24,82 / 30,22 / 30,71 | 34,58 / 47,48 / 52,82 | 19,95 / 36,66 / 36,66 | 77,54 / 94,25 / 94,25 | 50/50 |
| [A, APK mới](evidence/p3-1r/a-instrumented/latency-summary.json) | 53,34 / 15,24 / 15,00 | 0,30 / 1,27 / 1,69 | 26,82 / 40,04 / 43,44 | 35,70 / 51,71 / 58,91 | 25,64 / 63,35 / 63,35 | 84,42 / 134,86 / 134,86 | 47/47 |
| [B lần 1](evidence/p3-1r/b-standard/latency-summary.json) | 59,26 / 14,81 / 15,00 | 0,32 / 1,57 / 1,61 | 3,53 / 22,73 / 24,73 | 14,63 / 30,29 / 43,65 | 23,73 / 33,89 / 33,89 | 75,14 / 106,70 / 106,70 | 50/50 |
| [B lần 2](evidence/p3-1r/b-standard-2/latency-summary.json) | 59,25 / 15,03 / 15,23 | 0,27 / 1,24 / 1,59 | 4,25 / 20,62 / 20,62 | 17,35 / 33,78 / 45,55 | 21,56 / 47,48 / 47,48 | 83,93 / 109,28 / 109,28 | 48/48 |
| [C lần 1](evidence/p3-1r/c-standard-1/latency-summary.json) | 59,22 / 15,01 / 54,90 | N/A | 4,36 / 15,76 / 24,67 | 7,29 / 17,36 / 28,95 | 21,99 / 41,30 / 41,30 | N/A | 178/178 |
| [C lần 2](evidence/p3-1r/c-standard-2/latency-summary.json) | 59,61 / 15,11 / 54,38 | 0,65 / 1,40 / 3,29 | 2,63 / 16,26 / 27,38 | 6,79 / 21,03 / 32,72 | 23,66 / 48,79 / 48,79 | 99,30 / 121,29 / 123,59 | 181/181 |
| [C lần 3](evidence/p3-1r/c-standard-3/latency-summary.json) | 59,97 / 14,99 / 51,83 | 0,55 / 1,50 / 1,73 | 3,08 / 15,65 / 25,04 | 6,87 / 20,11 / 30,41 | 26,99 / 44,91 / 44,91 | 98,76 / 118,45 / 118,80 | 174/174 |

Nút Variable của bản fixture đầu che các bit cuối marker. Sai số theo timestamp Canvas và coverage của lượt C1 vẫn đo được, còn số cặp đúng frame bị thiếu. Đã chuyển nút ra ngoài marker rồi đo lại. CSV C2 dừng ghi sau 10,45 giây, đủ toàn bộ pha cuộn nhưng thiếu cuối đoạn đứng yên. C3 ghi đủ 11,58 giây theo phép đo fixture. Các tệp CSV mới chứa đoạn có benchmark cùng khoảng lề, giữ nguyên các hàng được thu. Replay [P3 trước đây](evidence/p3-1r/replay-previous-p3.json) và [baseline lặp lại](evidence/p3-1r/a-baseline/replay.json) chỉ dùng để kiểm chứng mô hình. Hai lượt A đo lại có p95 30,22 và 40,04 px; khác biệt tải và biến thiên qua lượt cần được giữ khi đọc mức cải thiện.

## Chuyển trạng thái, độ phủ và hồi quy

- C đạt 4.633/4.676 mẫu có bản dịch trên toàn ba chuỗi chuẩn, tính cả đoạn vào lại viewport. Có 4 mẫu sai lệch trên 60 px ở cùng lần vẽ khoảng 60 ms sau khi nút benchmark đặt trang về đầu từ vị trí 87,2 px. Cả bốn đoạn giữ vị trí cũ trước cú nhảy. Không thấy bằng chứng hoán đổi ID trong các mẫu này. Các mẫu đủ khả kiến bị mất hoặc đang tìm lại vẫn ở mẫu số. Không có mẫu vẽ đoạn đã rời hẳn viewport và không có mẫu render bị rơi do queue telemetry đầy.
- Trong hai lượt biến tốc C, sai số overshoot lớn nhất trong 250 ms sau dừng là 15,82 / 13,79 px ở lần dừng đầu và 18,82 / 17,99 px ở lần dừng thứ hai. Các mốc hồi phục Canvas sau lỗi cuối trong 350 ms đầu, yêu cầu ba mẫu liên tiếp đủ đoạn và trong 12 px, là khoảng 100–134 ms ở lần dừng đầu và 100–158 ms ở lần dừng thứ hai. Lượt C2 biến tốc có hồi phục ở mẫu giữ đoạn đổi chiều tăng tốc là 368 ms. Tiêu đề cố định giữ sai số 0 px. [Biến tốc lần 1](evidence/p3-1r/c-variable-1/latency-summary.json), [biến tốc lần 2](evidence/p3-1r/c-variable-2/latency-summary.json)
- PSS Anxi đo sau các chuỗi, ví dụ 197.302 KiB sau C3. `dumpsys cpuinfo` ghi trung bình Anxi 52% và fixture 28% trong khoảng 09:46:29–09:51:32, gồm nhiều chế độ và khoảng nghỉ. Chưa có CPU tách riêng theo pha/mode. [Log CPU](evidence/p3-1r/regression/cpu.txt)
- PASS hồi quy capture sạch và non-touchable. PNG ImageReader có 0 pixel marker magenta, màn hình có 480 pixel. Xác nhận ROI chỉ vẽ phần giao với hình chữ nhật. Kéo qua chữ Việt trong ROI tăng **Cuộn tay** từ 0 lên 1. **Dừng** từ AX để lại projection `null`, 0 service, 0 cửa sổ, 0 display ảo và 0 thread theo dõi. [Frame capture](evidence/p3-1r/regression/overlay-active-input.png), [màn hình](evidence/p3-1r/regression/overlay-screen.png), [ROI](evidence/p3-1r/regression/roi.png), [touch-through](evidence/p3-1r/regression/touch-through.png), [cleanup](evidence/p3-1r/regression/cleanup.txt)

Các ứng viên tiếp theo trong gate dọc là giảm độ tuổi ảnh từ producer và phát hiện tăng/giảm tốc bằng một phép đo dịch chuyển nhẹ có nhịp cao hơn giữa các lượt patch matching 15 Hz. Cần đo đồng thời độ trễ và overshoot trên chuỗi chuẩn lẫn chuỗi biến tốc. Các pha hai trục, zoom, OCR và AI nằm ngoài lượt này.

## Build, test và chạy lại

`dart format`, `flutter analyze`, `flutter test` (6 ca), `flutter build apk --debug`, Gradle `:app:testDebugUnitTest` (13 ca) và `:p1_fixture:assembleDebug` đều PASS. Hai APK đã cài trên Pixel 8 standalone. Gradle còn cảnh báo cấu hình deprecated sẵn có. Hướng dẫn tái hiện và phân tích CSV nằm ở [README](../README.md#đo-bù-trễ-p31-r).

# Kết quả P3.1-R2 — Tracking dọc hai nhịp

## Triển khai và kiểm thử tự động

Chế độ D thêm nhánh đo dịch chuyển dọc trên vùng chữ của frame RGBA đang mở. Nhánh này lấy kênh xanh tại 56 cột, gộp thành hai dải theo hàng và bỏ mép, vùng giữa có marker, tiêu đề và phần điều khiển. Bộ so khớp dùng tương đồng cosine, tìm trong cửa sổ hữu hạn theo khoảng thời gian quan sát, nội suy đỉnh và từ chối đỉnh cạnh tranh. Hai buffer profile và mảng điểm tương đồng được dùng lại. Không lấy tọa độ ground truth, tốc độ kịch bản hoặc mã frame fixture làm đầu vào cho predictor.

Matcher 15 Hz vẫn quyết định vị trí tuyệt đối và ID. Renderer dùng hiệu dịch tích lũy từ frame neo đến quan sát nhanh gần nhất rồi dự đoán phần còn thiếu từ timestamp của quan sát đó. Khóa phiên, generation, geometry, stream và epoch ngăn ghép nhầm mốc. Nhánh nhanh có thể cập nhật Canvas độc lập. Nếu dấu vết nhanh không đủ tin cậy, D dùng predictor của C. Khi xác định jump, các đoạn đang di chuyển chờ kết quả precise ở vị trí mới. Tiêu đề cố định, cửa sổ inline, bố cục chữ và alpha 0,62 dùng cùng đường vẽ. Giới hạn ngoại suy vẫn là 105 ms và 36 px.

Thay đổi nằm ở `FastVerticalMotion.kt`, `TrackingPipeline.kt`, `VerticalMotion.kt`, `FrameGeometry.kt`, các lớp native overlay, nút debug Flutter và `tools/p3_latency.py`. Fixture giữ nguyên kịch bản để phép so sánh C/D dùng cùng đầu vào. Đã chạy dart format, flutter analyze, 6 test Flutter, 19 test Kotlin, build APK debug và fixture. Sáu ca Kotlin mới kiểm tra dịch chuyển, mẫu lặp, ảnh trống, timestamp 30/60 Hz, dừng, đổi dấu vận tốc, mất mẫu, rebasing và jump. Trình phân tích vẫn tạo đúng kết quả khi chạy lại raw CSV chế độ C ở P3.1-R.

## Kết quả trên Pixel 8 standalone

**Gate cuộn dọc 320 px/s: PASS trên cả ba lượt D.** Ngưỡng p95 12 px áp dụng cho toàn bộ pha, gồm chuyển tốc. Phép thử nhảy về đầu trang phát hiện lớp dịch cũ còn hiện ngắn hạn. Kết quả giới hạn ở fixture portrait trên Pixel 8.

| Lượt | Canvas p95 (px) | Giữa cập nhật p95 (px) | 200 ms đầu / phần còn lại, Canvas p95 (px) | Độ phủ tại Canvas | Capture / precise / fast / Canvas (Hz) | Capture→update p95 (ms) | Fast p95 (ms) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [C đối chứng](evidence/p3-1r2/c-standard/latency-summary.json) | 11,00 | 16,99 | 19,37 / 6,28 | 183/183 | 59,11 / 15,00 / — / 54,39 | 40,65 | — |
| [D1](evidence/p3-1r2/d-standard-1/latency-summary.json) | 8,86 | 10,54 | 10,07 / 8,86 | 195/195 | 58,32 / 15,02 / 43,78 / 59,98 | 54,20 | 11,99 |
| [D2](evidence/p3-1r2/d-standard-2/latency-summary.json) | 8,00 | 10,07 | 12,87 / 5,25 | 199/199 | 58,50 / 14,83 / 34,96 / 60,02 | 52,50 | 9,77 |
| [D3](evidence/p3-1r2/d-standard-3/latency-summary.json) | 9,65 | 11,68 | 20,40 / 6,19 | 193/193 | 60,13 / 15,24 / 35,29 / 60,12 | 66,87 | 11,61 |

C và D chạy cùng APK, fixture, viewport và phiên MediaProjection. C đạt 12 px tại Canvas trong lượt đối chứng mới, nhưng giữa các cập nhật vẫn vượt ngưỡng. Số đo lịch sử C được giữ riêng. D giữ đủ 587/587 mẫu tại Canvas trong pha vừa, không có mẫu lệch trên 60 px ở ba chuỗi chuẩn. Tính cả chuỗi, số mẫu đủ khả kiến nhưng thiếu bản dịch ở D1/D2/D3 là 15/22/20. Chúng nằm trong mẫu số và xuất hiện ở các pha khác. Mỗi lượt có ground truth, kết quả precise, trace Canvas và thống kê theo pha. Tất cả 2.131 tham chiếu fast trong các lần vẽ D của năm lượt đều có bản ghi tương ứng. Queue telemetry báo 0 lần loại bản ghi trong các pha đã đo.

Cấu hình AVD 4 vCPU, 4096 MB. Android 17 x86_64 báo MemTotal 4.006.168 KiB và page size 16 KB. Host còn ít RAM trong các lượt đo, xem `device.txt` từng lượt. Không chạy Gradle hay screenrecord. CPU đo nhanh sau lượt chuẩn C là 55,5% và D1 là 81,4% theo thang `top`. PSS tương ứng 220.490 và 186.212 KiB, lấy ngay sau lượt, có thể dao động theo tải và GC. Hai profile dùng tổng 14.688 byte mỗi stream trên geometry này, cấp phát lại khi khởi tạo stream và tái dùng giữa frame. Chưa có profiler tách tổng allocation rate của từng nhánh. Nhịp đặt 30 Hz cộng các frame neo precise dẫn tới 34,96–43,78 Hz thực đo ở pha vừa. Chưa có lượt kiểm soát 30 Hz cố định hoặc phép đo trình bày vật lý.

## Biến tốc và hồi quy

- [C biến tốc](evidence/p3-1r2/c-variable/latency-summary.json), [D biến tốc 1](evidence/p3-1r2/d-variable-1/latency-summary.json) và [D biến tốc 2](evidence/p3-1r2/d-variable-2/latency-summary.json) dùng cùng hai pha dừng. Overshoot tối đa sau dừng là 13,18 và 18,04 px ở C, 10,22 và 13,17 px ở D1, 11,70 và 13,64 px ở D2. Sau đổi hướng trong chuỗi chuẩn, thời gian ổn định theo ba mẫu Canvas liên tiếp là 185 ms ở C và 67–91 ms ở D.
- Đứng yên ở đầu các lượt chuẩn có p95 0 px và tiêu đề cố định giữ sai số 0 px. Khi mở lượt biến tốc D2 từ vị trí cuộn 87,2 px, fixture nhảy về đầu. Nhánh nhanh nhận kết quả `AMBIGUOUS` (độ tin cậy 0,62), ngắt chuỗi tích lũy và rơi về tọa độ cũ. Canvas còn vẽ các đoạn cũ ở 32,6, 48,3 và 81,2 ms. Kết quả precise mới lên Canvas ở khoảng 99,4 ms. Pha đứng yên của lượt này có p95 87,97 px do các mẫu đầu đó. Các ID cùng lệch một lượng và về đúng vị trí, không có bằng chứng hoán đổi đoạn. Xếp ca loại bỏ overlay cũ khi reset là FAIL. Nhánh phân biệt jump với ảnh mơ hồ còn cần xử lý.
- ROI và viewport PASS khi cuộn tay. Sau thao tác kéo xuyên chữ Việt và kéo ngược, fixture tăng bộ đếm 0→2, các đoạn ra khỏi viewport biến mất và trở lại bên trong ROI. Window báo `NOT_TOUCHABLE`, alpha 0,62. Ảnh capture sạch trong phiên (xuất khi bắt đầu lượt C) có 0 pixel marker magenta, màn hình D có 480. Các lượt D chạy qua cùng cổng kiểm tra capture sạch. Dừng từ AX trả projection về `null` và còn 0 service, window, virtual display hoặc tracking thread. [ROI](evidence/p3-1r2/regression/roi.png), [kéo xuyên và đảo chiều](evidence/p3-1r2/regression/reverse-through-roi.png), [cleanup](evidence/p3-1r2/regression/cleanup.txt)

Dừng tại P3.1-R2 để review. Kết quả cuộn vừa đạt mục tiêu. Reset trang lớn vẫn có độ lệch thoáng qua và hiệu năng trên thiết bị thật chưa được xác minh.

# Kết quả P3.2 — Theo dõi ngang và hai trục

**Gate P3.2: FAIL.** Mode E hoạt động qua MediaProjection trên Pixel 8 standalone. Cả ba nhóm dọc, ngang và chéo đều vượt ngưỡng 12 px trong pha vừa. Baseline lịch sử `bc34d6e` vẫn ghi kết quả P3.1-R2 riêng.

## Kiến trúc thử nghiệm

- A–D dùng lại đường so khớp dọc. E thêm so khớp điểm mực và nền theo X/Y tại hai nhịp. Bộ precise dùng ảnh luma giảm mẫu 2× ở khoảng 15 Hz và so lại mẫu gốc gần vị trí gợi ý của fast. Fast đọc điểm trực tiếp trên plane RGBA ở nhịp đặt 30 Hz. Hai nhánh giữ các điểm tham chiếu gốc và có giới hạn số vị trí thử. Nhánh fast bỏ tiêu đề cố định và publish observation ngay trong vòng đời ảnh.
- So sánh phương án ở mức thiết kế: phép chiếu hàng của D cho đối chứng dọc, thêm phép chiếu cột có chi phí thấp nhưng khó xác nhận hai thành phần độc lập khi văn bản bị clip hoặc chạy chéo. Chọn match điểm 2D quanh dự đoán để xác minh chuyển động bằng cùng một tập đặc trưng. Phase correlation, optical flow và OpenCV chưa được benchmark riêng. Bản thử dùng thư viện hiện có.
- Observation bất biến gắn session, generation, geometry revision, stream, epoch và frame. Fusion lấy hiệu vị trí fast giữa đúng frame neo precise và quan sát gần nhất trong cùng epoch, sau đó ngoại suy tối đa 105 ms và 36 px theo độ lớn vector. Block chỉ tham gia khi có hỗ trợ từ match pixel. Quan sát mới có thể loại riêng block có vị trí cũ bị bác bỏ. Renderer dịch bốn cạnh rồi clip theo viewport và ROI trên cùng cửa sổ inline.
- Cho P3.3 có thể tái sử dụng mapping capture/CV/screen, mốc thời gian và lifecycle của observation, cơ chế rebase, hỗ trợ theo ID, transform trước clip và trace Canvas. P3.2 chỉ định nghĩa transform tịnh tiến.

## Lượt đo 320 px/s

Tất cả số p95 sai số dùng khoảng cách tâm Euclid theo screen px. Coverage là số mẫu được vẽ chia số mẫu định danh đủ khả kiến tại Canvas, gồm cả mẫu mất dấu. Sai số đúng frame là của matcher precise tại frame nguồn tương ứng. Trace chuyển tốc nằm trong kết quả chính. Bài chéo dùng `vx = vy ≈ 226,27 px/s` theo hướng scroll fixture. Ở bài biến tốc, các trục chạy khác tốc độ, ví dụ X giảm từ 260 về 0 px/s trong khi Y giữ 90 px/s.

| Lượt | Canvas p95 (px) | Giữa cập nhật p95 (px) | Coverage Canvas | Capture→update p95 (ms) | Đúng frame p95 (px) | Capture / precise / fast (Hz) | Fast p95 (ms) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [D dọc](evidence/p3-2/d-vertical-1/latency-summary.json) | 15,05 | 18,40 | 180/180 | 85,11 | 1,30 | 51,94 / 14,84 / 28,03 | 13,63 |
| [E dọc 1](evidence/p3-2/e-vertical-1/latency-summary.json) | 13,27 | 22,83 | 181/181 | 99,91 | 0,73 | 36,00 / 15,43 / 26,79 | 34,25 |
| [E dọc 2](evidence/p3-2/e-vertical-2/latency-summary.json) | 20,27 | 32,28 | 170/170 | 122,36 | 0,93 | 26,45 / 14,11 / 23,97 | 35,63 |
| [E dọc 3](evidence/p3-2/e-vertical-3/latency-summary.json) | 24,85 | 33,74 | 155/155 | 154,09 | 0,71 | 26,09 / 13,91 / 23,67 | 41,31 |
| [E ngang 1](evidence/p3-2/e-horizontal-1/latency-summary.json) | 19,49 | 20,57 | 162/162 | 143,88 | 1,39 | 32,53 / 15,01 / 26,69 | 32,11 |
| [E ngang 2](evidence/p3-2/e-horizontal-2/latency-summary.json) | 30,59 | 94,77 | 92/98 | 217,19 | 1,15 | 23,61 / 15,74 / 16,70 | 113,17 |
| [E ngang 3](evidence/p3-2/e-horizontal-3/latency-summary.json) | 19,67 | 24,08 | 146/146 | 142,87 | 1,59 | 29,03 / 15,32 / 24,79 | 38,76 |
| [E chéo 1](evidence/p3-2/e-diagonal-1/latency-summary.json) | 66,21 | 73,88 | 63/71 | 164,81 | 1,47 | 26,60 / 14,13 / 23,28 | 49,99 |
| [E chéo 2](evidence/p3-2/e-diagonal-2/latency-summary.json) | 64,28 | 84,88 | 63/73 | 173,84 | 1,69 | 37,23 / 14,53 / 28,71 | 43,78 |
| [E chéo 3](evidence/p3-2/e-diagonal-3/latency-summary.json) | 35,89 | 56,59 | 60/70 | 171,66 | 1,64 | 33,29 / 14,98 / 27,85 | 37,62 |

Tất cả lượt dùng Pixel 8 x86_64, Android 17 API 37, 16 KB, 4 vCPU, khoảng 4 GB guest, 1080×2400. D và E dọc dùng cùng hai APK và cùng phiên capture. Các lượt ngang và chéo dùng cùng phiên Planar. Không chạy screenrecord hoặc Gradle build trong các pha định lượng. RAM host biến thiên, các daemon build đã được dừng sau E dọc 2. Kết quả D mới không tái lập mốc lịch sử trong lượt này, vì vậy mức chênh lệch D/E không phải phép đo hiệu năng có kiểm soát. [Thông tin ban đầu](evidence/p3-2/device.txt) · [Thông tin sau khi dừng daemon](evidence/p3-2/device-after-build-daemons.txt)

Sai số precise đúng frame của E trong các mẫu ghép được vẫn ở 0,71–1,69 px p95. Nút thắt thấy rõ nằm ở chi phí xử lý và độ tươi: E đo được 23,61–37,23 Hz capture trong pha vừa, p95 fast 32,11–113,17 ms, p95 xử lý precise 60,39–85,63 ms. Nhịp báo precise khoảng 14–16 Hz và hàng đợi trace báo 0 lần loại ở các pha vừa. Các pha chéo còn giảm coverage khi mẫu bị cắt và đoạn mất match. Chưa có profiler tách riêng vòng so khớp, quản lý ảnh và allocation. Hướng tối ưu trong P3.2 là giảm chi phí mỗi candidate bằng xác minh thô rồi tinh và dùng lại vùng mẫu, sau đó đo lại trên cùng điều kiện trước khi chuyển giai đoạn.

## Build và kiểm thử tự động

| Kiểm tra | Kết quả |
| --- | --- |
| `dart format lib/features/diagnostics/tracking_diagnostics.dart` | PASS |
| `flutter analyze` | PASS |
| `flutter test` | PASS, 6 ca |
| `gradlew -p android :app:testDebugUnitTest :p1_fixture:assembleDebug` | PASS, 25 ca Kotlin và APK fixture |
| `flutter build apk --debug` | PASS, APK Anxi; minSdk 34, compileSdk 36, targetSdk 36 |
| `python -m unittest discover -s tools -v` | PASS, 2 ca. Khớp kết quả JSON D1 lịch sử và dựng lại bounds bằng cả hai trục. |
| `adb install -r` Anxi rồi fixture | PASS trên Pixel 8 standalone |

APK dùng để đo nằm tại `build/app/outputs/flutter-apk/app-debug.apk` và `build/p1_fixture/outputs/apk/debug/p1_fixture-debug.apk`. Các thư mục lượt đo chứa ground truth, predictions, render, fast motion và hai JSON. Cách chạy lại trong [README](../README.md#kiểm-thử-tracking-hai-trục-p32).

## Chuyển tốc, gián đoạn và hồi quy

- Hai lượt VAR chạy đủ chuỗi tăng tốc, giảm riêng X, dừng, đảo riêng X và đảo cả hai trục. Overshoot Canvas tối đa trong 250 ms đầu sau hai lần dừng là 0,00 / 20,15 px ở VAR 1 và 6,35 / 17,91 px ở VAR 2, tính theo hướng chuyển động trước dừng. Thời gian về ba mẫu đủ đoạn liên tiếp trong 12 px ở pha đảo riêng X là khoảng 742 / 853 ms. Reset đầu VAR 2 từ (20, 60) px để lại khoảng lệch 63 px trong các mẫu đầu. [VAR 1](evidence/p3-2/e-planar-variable-1/latency-summary.json) · [VAR 2](evidence/p3-2/e-planar-variable-2/latency-summary.json)
- Thử bước nhảy X 87,2 px có tám mẫu Canvas sai trên 12 px, sai lệch lớn nhất 87,23 px và mẫu sai cuối ở 16,80 ms tính từ lần vẽ ground truth đầu pha. Không thấy đoạn đúng trong phần còn lại của pha X hoặc sau bước nhảy thuần Y trong chuỗi này. Khi nhảy về gốc theo cả X/Y, đoạn đúng đầu tiên xuất hiện lại sau khoảng 354 ms. Invalidation và reacquisition còn thiếu ổn định. [Trace bước nhảy](evidence/p3-2/e-planar-jumps/latency-summary.json) · [Đối chiếu theo pha](evidence/p3-2/identity-and-jumps.json)
- Không thấy đoạn đã rời hẳn viewport còn vẽ trong 10 lượt chuẩn. Khi đảo chiều, coverage ở ngoài pha vừa còn giảm do mất dấu hoặc tìm lại. Heuristic kiểm tra các mẫu sai trên 12 px mà lại nằm trong 12 px quanh một ID khác đếm được 0 trên các lượt. Ca hai neo khác ID có nội dung trùng và cùng khả kiến chưa được xác minh trên emulator. Unit test kiểm tra từ chối mẫu tuần hoàn.
- Snapshot ngoài pha đo của E dọc ghi CPU 88,0% theo thang `top` và PSS 183.442 KiB. E Planar ghi 76,0% và 189.197 KiB. Chưa đo CPU đối chứng mới có kiểm soát hoặc allocation rate. [Snapshot dọc](evidence/p3-2/e-vertical-snapshot.txt) · [Snapshot Planar](evidence/p3-2/e-planar-snapshot.txt)

| Ca | Trạng thái | Bằng chứng |
| --- | --- | --- |
| D và E dọc 320 px/s | FAIL | D đối chứng mới 15,05 px. E vượt 12 px cả ba lượt và vượt 120 ms ở hai lượt. |
| E ngang 320 px/s | FAIL | p95 19,49–30,59 px. Coverage Canvas 400/406; lượt 2 còn 92/98. |
| E chéo 320 px/s | FAIL | p95 35,89–66,21 px. Coverage Canvas 186/214. |
| Đứng yên và tiêu đề cố định | PASS | Các pha đứng yên chuẩn giữ sai số nhỏ, tiêu đề có sai số 0 px. Reset là ca riêng. |
| Biến tốc và đảo hướng | FAIL | Sai số ở giảm tốc và đảo hướng còn vượt 12 px. Recovery ở trên. |
| Reset ngang, dọc và chéo | FAIL | Còn vẽ stale khi nhảy ngang, mất đoạn trong các pha nhảy và tìm lại chậm khi về gốc. |
| Clip viewport và ROI | PASS cho clip | Synthetic kiểm tra bốn cạnh/góc, Canvas không vẽ đoạn offscreen ở các lượt chuẩn. ROI thủ công cắt bốn đoạn ở cả X/Y. [ROI](evidence/p3-2/roi.png) |
| Clean capture và touch-through | PASS | ImageReader 0 pixel marker, ảnh màn hình 480. Kéo chéo xuyên đoạn dịch làm bộ đếm tăng 0→1. Window `NOT_TOUCHABLE`, alpha 0,62. [Capture](evidence/p3-2/planar-capture.png) · [Màn hình](evidence/p3-2/planar-screen.png) · [Sau kéo](evidence/p3-2/touch-after.png) · [Window](evidence/p3-2/overlay-window.txt) |
| Xoay, geometry và ROI cũ | PASS | Resize capture 2400×1080, bỏ overlay cũ. Về portrait tạo lại bản dịch toàn viewport, ROI cũ đã được bỏ. Fixture landscape chưa cấp đủ neo mới. [Landscape](evidence/p3-2/landscape-invalidated.png) · [Portrait](evidence/p3-2/portrait-restored.png) |
| Dừng qua AX | PASS | Projection `null`, còn 0 service, window, virtual display và thread liên quan. [Cleanup](evidence/p3-2/cleanup.txt) |
| App ngoài fixture, thiết bị ARM64, zoom/reflow | UNVERIFIED | Milestone đo trên một Pixel 8 standalone và hai fixture. |

Dừng ở P3.2. Ưu tiên giảm chi phí xác minh 2D và cải thiện hồi phục khi clip hoặc nhảy lớn, rồi đo lại toàn bộ ngưỡng trên emulator trước khi mở P3.3.

# Kết quả P3.2-R

## R0 và đối chứng Mode D

Hai bản Anxi được cài lần lượt trên cùng một Pixel 8 standalone và dùng cùng APK fixture. Baseline `bc34d6e` được build trong worktree riêng. Bản `22f2307` có SHA-256 của APK đo ở P3.2. Cả hai lượt mỗi bản chạy với Gradle và screenrecord dừng. RAM host vẫn biến thiên theo lượt. [APK, cấu hình](evidence/p3-2-r/setup.txt)

| Bản và lượt | Canvas / giữa cập nhật p95 (px) | Capture→update p95 (ms) | Capture / precise / Canvas (Hz) |
| --- | ---: | ---: | ---: |
| [bc34d6e, 1](evidence/p3-2-r/bc34d6e-d1/latency-summary.json) | 11,87 / 12,48 | 55,52 | 59,06 / 14,97 / 60,00 |
| [bc34d6e, 2](evidence/p3-2-r/bc34d6e-d2/latency-summary.json) | 10,59 / 11,01 | 50,50 | 58,45 / 15,03 / 60,02 |
| [22f2307, 1](evidence/p3-2-r/22f2307-d1/latency-summary.json) | 8,44 / 13,53 | 57,73 | 58,24 / 14,98 / 58,94 |
| [22f2307, 2](evidence/p3-2-r/22f2307-d2/latency-summary.json) | 9,73 / 10,05 | 46,30 | 59,18 / 15,00 / 60,02 |

Bốn lượt qua hai ngưỡng chính. Không tái hiện được lỗi Mode D 15,05 px của lần đo trước. Hai lượt mỗi bản và RAM biến thiên chưa đủ để quy nguyên nhân cho môi trường hoặc khẳng định cải thiện D.

Mode E với Perfetto đo p95 **41,48 ms** cho callback, **41,44 ms** giữ Image, **16,40 ms** tuổi ảnh khi acquire, **10,63 ms** sao chép luma, **26,75 ms** fast match và **34,41 ms** precise match. Ở nhánh fast, cửa sổ đầu có 1.172 lượt chấm điểm p95 và 56.533 lần đọc sample p95. Fallback thứ nhất góp tới 1.684 lượt chấm p95. Payload mảng điểm cấp phát p95 24.000 byte ở fast và 47.808 byte ở precise. Đây là ước lượng lượng cấp phát từ mảng điểm đã tạo, không gồm object, bitmap hay tổng allocation heap. Template đã warm up trước pha vừa, nên bộ đếm template ở pha này bằng 0. [Trace và phân vị](evidence/p3-2-r/e-vertical-trace-on/profile.json)

Trên cùng APK và phiên chia sẻ, lượt E tắt/bật Perfetto lần lượt đạt 26,24/40,71 Hz capture và 106,76/26,77 ms fast p95. Lượt tắt trace có nhiễu lớn hơn. Một cặp lượt chưa tách được overhead Perfetto khỏi tải và biến thiên runtime. Đánh giá chất lượng F dùng lượt tắt trace.

## Candidate K và O

**K** dùng luma giảm mẫu trong pool tối đa ba buffer. Capture sao chép vào bộ nhớ sở hữu riêng, đóng Image rồi chuyển frame mới nhất cho worker. Worker xử lý ít điểm ảnh trên các vùng chữ giữa hai frame, bỏ tiêu đề, lọc peak lặp và dùng đồng thuận dịch chuyển. Cùng worker tạo fast observation và precise result cho đúng một frame khi tới nhịp precise. Giữ mẫu nhận diện gốc, dùng dự đoán theo thời gian đã trôi, xác minh thô rồi tinh và giới hạn số candidate. Fusion dùng cửa sổ 105 ms và vector tối đa 36 px. Khi fast thiếu căn cứ, precise gần đây có thể dự đoán cho các ID có chuyển động nhất quán.

**O** sàng lọc offline với OpenCV 4.12.0, `goodFeaturesToTrack`, LK hai chiều và lọc độ nhất quán. Dữ liệu là crop ảnh capture sạch, dịch bằng vector đã biết. Benchmark desktop một luồng có p95 0,10–0,26 px cho dọc/ngang/chéo và 6,68–7,53 ms xử lý. Ca đảo hướng giữ 38/38 cặp, ảnh trống từ chối đầy đủ. Hai phương án chưa được so trên cùng các cặp frame Android. [Kết quả desktop](evidence/p3-2-r/desktop-opencv.json) · [OpenCV LK](https://docs.opencv.org/4.x/d4/dee/tutorial_optical_flow.html)

AAR `org.opencv:opencv:4.12.0` từ Maven Central khai báo Apache-2.0. Kiểm tra tĩnh xác nhận thư viện OpenCV và C++ đi kèm cho x86_64 lẫn arm64-v8a có các segment LOAD căn 16 KB. K được chọn làm Mode F để đo Android với dependency hiện tại. OpenCV chưa được đóng gói, nên chưa có số tăng kích cỡ APK, kiểm tra zip alignment, nạp thư viện hay đo bộ nhớ Mat trên Android. [AAR và ELF](evidence/p3-2-r/opencv-aar.json) · [Maven Central](https://central.sonatype.com/artifact/org.opencv/opencv/4.12.0) · [Yêu cầu Android 16 KB](https://developer.android.com/guide/practices/page-sizes)

## Kết quả Mode F trên Pixel 8

**Gate P3.2-R: FAIL.** Các đề nghị 12 px Canvas, 120 ms capture→update và 99% coverage giữ nguyên. Các lượt sàng lọc đã vượt ngưỡng sai số theo cả ba hướng, nên chưa mở rộng sang ma trận nghiệm thu 3/3/3/2. Lượt dọc thô đầu tiên được đọc khi CSV còn ghi và được giữ riêng để chẩn đoán. Bảng dùng các lượt hoàn chỉnh với Perfetto tắt.

| Lượt | Canvas / giữa cập nhật p95 (px) | Coverage Canvas | Capture→update p95 (ms) | Đúng frame p95 (px) | Capture / precise / fast (Hz) | Fast / precise p95 (ms) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| [Dọc](evidence/p3-2-r/f-vertical-trace-off/latency-summary.json) | 20,32 / 23,67 | 196/196 | 45,84 | 0,83 | 59,38 / 15,49 / 30,01 | 3,74 / 11,33 |
| [Ngang](evidence/p3-2-r/f-horizontal-1/latency-summary.json) | 35,88 / 44,99 | 120/122 | 71,47 | 1,43 | 41,09 / 14,79 / 28,17 | 18,07 / 34,27 |
| [Chéo](evidence/p3-2-r/f-diagonal-1/latency-summary.json) | 48,46 / 51,47 | 71/77 | 61,26 | 1,34 | 53,31 / 14,86 / 30,02 | 1,97 / 18,97 |

Trong hai lượt Perfetto dọc, E→F giảm callback p95 **41,48→25,51 ms**, thời gian giữ ảnh **41,44→25,44 ms**, luma copy **10,63→6,88 ms**, fast matching **26,75→2,42 ms** và precise matching **34,41→16,21 ms**. F đạt p95 chờ mailbox 4,89 ms và tuổi fast observation khi publish 27,80 ms. Capture dọc gần 60 Hz; capture ngang còn 41,09 Hz. Chưa có phép đo CPU/memory có kiểm soát giữa các phiên. Snapshot F ghi CPU 69,2–76,0% theo `top` và PSS 191.817–206.965 KiB. Pool ở 1080×2400 giữ tối đa 1.944.000 byte luma, ngoài bản luma trước của worker 648.000 byte và scratch. Chưa đo tổng allocation rate, thời gian riêng của khởi tạo template hoặc so hai cách bố trí worker. [Perfetto F](evidence/p3-2-r/f-vertical-trace-on/profile.json) · [Snapshot dọc](evidence/p3-2-r/f-vertical-trace-off/environment.txt)

Sai số precise đúng frame vẫn thấp. Sai số tới Canvas ở lượt ngang vẫn 35,88 px p95 ngay trong nhóm `FAST_2D`. Lượt chéo có 10/37 fast observation mơ hồ. Nhóm không có hỗ trợ chung giữa fast và neo precise có 9 mẫu đã vẽ, p95 51,94 px. Các số liệu chỉ ra giới hạn ở chất lượng motion và fusion khi mất hỗ trợ, ngoài phần độ trễ còn lại. Không quan sát thấy mẫu đặt gần ID khác theo heuristic hình học hoặc mẫu vẽ đoạn đã rời viewport trong các lượt F chính. [Phân tích fusion](evidence/p3-2-r/fusion-screening.json)

| Ca | Kết quả | Quan sát |
| --- | --- | --- |
| Dọc, ngang, chéo | FAIL | Đạt độ trễ cập nhật, cả ba vượt ngưỡng Canvas. Ngang và chéo dưới mục tiêu coverage 99%. |
| Dừng gấp, đảo X, đảo cả hai trục | FAIL | VAR ghi overshoot tối đa 6,68 và 16,26 px sau hai lần dừng. Sau đảo riêng X và đảo cả hai trục cần khoảng 646 và 417 ms để đạt ba mẫu liên tiếp trong 12 px. [VAR](evidence/p3-2-r/f-variable-1/latency-summary.json) |
| Bước nhảy X, Y, XY | FAIL | 14 mẫu sai ở bước X, mẫu sai cuối 67,37 ms. Trong pha Y không ghi được đoạn đúng. Trở về gốc sau bước XY vẽ mẫu đúng đầu tiên sau 92,48 ms. [JUM](evidence/p3-2-r/f-jumps/latency-summary.json) |
| Đứng yên, tiêu đề cố định | PASS trên lượt chuẩn | Tiêu đề p95 bằng 0. Reset và gián đoạn là ca riêng ở trên. |
| Capture sạch, touch-through | PASS | Marker 0 pixel trong capture, 480 trên ảnh màn hình. Kéo chéo xuyên bản dịch làm bộ đếm 0→1; khả năng tìm lại sau kéo mạnh còn hạn chế. [Frame sạch](evidence/p3-2-r/capture-input.png) · [Sau kéo](evidence/p3-2-r/touch-after.png) |
| Clip ROI, xoay | PASS | Canvas cắt phần vượt ROI. Overlay cũ biến mất ở landscape và vẽ lại toàn viewport khi về portrait. [ROI](evidence/p3-2-r/roi.png) · [Landscape](evidence/p3-2-r/landscape.png) · [Portrait](evidence/p3-2-r/portrait-restored.png) |
| Stop qua AX | PASS | Projection `null`, còn 0 service, virtual display, overlay window và thread tracking. [ADB cleanup](evidence/p3-2-r/cleanup.txt) |
| Revocation riêng, ID trùng đồng thời, máy thật | UNVERIFIED | Chưa chạy ca Android thu hồi quyền riêng hoặc hai block trùng cùng hiện diện ở lượt này. |

`dart format`, `flutter analyze`, 6 test Flutter, 30 test Kotlin, 2 test Python, build APK Anxi và fixture đều PASS. Đã cài APK Anxi và chạy Mode F với quyền chia sẻ một ứng dụng trên Pixel 8. Dừng ở P3.2-R. Bước review tiếp theo cần đối chiếu độ chính xác của observation liên khung trên cùng cặp frame và tìm nguyên nhân mất hỗ trợ ở phần nội dung bị clip.

# Kết quả P3.3 — Zoom hình học

## Quyết định phát triển

- **Technical Gate: FAIL.** Giữ kết quả kỹ thuật đã ghi của P3.2 và P3.2-R cùng các ngưỡng lịch sử.
- **Development Decision: GO — accepted technical debt.** Chủ dự án chấp nhận hạn chế của tracking hai trục cho MVP PRM393 một tuần và duyệt bắt đầu P3.3 từ `be8b92f`.

## Triển khai

Mode G lấy landmark độ tương phản cao trong các block được seed ở 1×. Matcher giữ mẫu gốc, tìm quanh vị trí dự đoán với cửa sổ có giới hạn và loại đỉnh gần bằng nhau. Từng cặp landmark đề xuất phép tịnh tiến và scale đồng nhất trong khoảng 0,85–2,15×. Fit cuối dùng các điểm đồng thuận để tìm tâm tịnh tiến và scale, rồi kiểm tra hỗ trợ riêng từng block. Tiêu đề được bám độc lập. Mẫu zoom và tọa độ từng frame do fixture ghi riêng, chỉ dùng để tính báo cáo.

Mode G sao chép luma vào pool có giới hạn và đóng ảnh trước khi giao worker. Canvas đổi bounds qua hệ tọa độ capture/CV/screen, clip sau biến đổi, làm to chữ bằng scale của Canvas và tái dùng `StaticLayout` ở kích cỡ gốc. Giữ cửa sổ inline riêng, alpha 0,62 và các Mode A–F. Fixture Zoom dùng cùng giao thức hiệu chuẩn nhưng có task riêng và kịch bản độc lập. Không dùng OpenCV hay thêm dependency.

## Lượt benchmark chuẩn trên Pixel 8 standalone

| Pha | Sai số tâm Canvas / giữa cập nhật p95 (px) | Sai số biên cực đại theo mẫu p95 (px) | Sai số scale Canvas p95 (×) | Coverage Canvas / giữa cập nhật | Capture→update p95 (ms) | Xử lý p95 (ms) |
| --- | ---: | ---: | ---: | --- | ---: | ---: |
| Zoom-in 1,0→1,5× | 5,42 / 6,94 | 6,78 | 0,019 | 236/236, 684/684 | 41,85 | 11,56 |
| Pan + zoom 1,5→2,0× | 10,16 / 13,37 | 11,65 | 0,021 | 230/230, 603/603 | 54,48 | 15,23 |
| Zoom-out 2,0→1,0× | 11,86 / 14,37 | 14,49 | 0,030 | 358/358, 943/943 | 49,78 | 24,70 |
| Về gốc 1,0× | 0,15 / 2,07 | 0,18 | 0,000 | 112/112, 308/308 | 57,14 | 10,82 |

Sai số scale khi ghép đúng frame p95 0,002–0,003× ở các pha chuyển động. Tiêu đề đứng yên có sai số Canvas 0 px. Không thấy đoạn đã ra hẳn viewport còn vẽ trong lượt chuẩn. Mục tiêu tham chiếu 12 px tại Canvas và 120 ms cập nhật đạt trong mẫu này. Giữa cập nhật còn vượt 12 px ở pan + zoom và zoom-out. Đây là phép đo trên một fixture và một lượt chuẩn, không đo thời điểm trình bày vật lý của màn hình. [CSV và phân vị](evidence/p3-3/zoom-standard-initial/summary.json) · [Ảnh khi thu nhỏ qua 1,48×](evidence/p3-3/zoom-enlarged.png)

Pinch trên Pixel 8 đi xuyên overlay (bộ đếm 43 ở 2×). Tracking thân bài khi pinch nhanh: FAIL; tiêu đề còn hiển thị. ROI khi zoom và cleanup riêng của lượt này: UNVERIFIED do phiên emulator đã kết thúc. Quyết định phát triển: GO với hạn chế đã ghi nhận.

## MVP fast-track · kiểm thử trên Pixel 8 standalone

**Development Decision: GO — accepted technical debt.** Các kết quả Technical Gate FAIL ở P3.2, P3.2-R và pinch nhanh P3.3 vẫn giữ nguyên. Luồng sản phẩm dùng ML Kit Latin bundled và tái tạo anchor từ OCR sau khi mất dấu. Mode D, F, G phục vụ kiểm thử trong Developer. Phần sản phẩm dùng một tracker hình học với xác minh điểm ảnh khi nội dung đứng yên, cùng hai kiểu hiển thị.

| Ca kiểm thử | Kết quả | Quan sát |
| --- | --- | --- |
| OCR từ ứng dụng ngoài và Gemini thật | PASS | Android báo RECORD_CONTENT_TASK cho Chrome. Trang example.org trả sáu khối OCR ở frame đầu. Gemini chuyển đoạn tiếng Anh sang tiếng Việt. Trên Project Gutenberg, tiêu đề và nội dung truyện cũng được dịch. |
| Trực tiếp và đổi nội dung | PASS chức năng | Tự nhận diện lại khi đổi từ example.org sang truyện trong Chrome. Bản dịch trang trước rời lớp phủ. Chưa đo sai số bám từng frame ngoài fixture. |
| Toàn màn hình thủ công | PASS | AX chuyển sang FULL. Màn hình giữ nguyên cho đến khi bấm Dịch ngay, OCR báo 29 khối và cửa sổ nổi trả chữ Việt. |
| Vùng chọn thủ công | PASS | Kéo, xác nhận và bấm Dịch ngay. OCR báo 6 khối trong vùng, cửa sổ nổi hiển thị đoạn Alice. |
| Vùng chọn tự động | PASS | Bật Auto, xác nhận ROI, không bấm Dịch ngay. Bản dịch xuất hiện trong cùng phiên sau khi khôi phục kết nối. |
| ROI khi zoom | UNVERIFIED | Chưa có lượt đủ bằng chứng trên APK bàn giao. |
| Inline và Floating | PASS chức năng | Inline đã xuất hiện trên trang Chrome và cuộn vẫn tới Chrome. Floating hiện bản dịch, có thể kéo và resize. Inline có thể đọc khó khi chữ nguồn nhỏ. Cửa sổ nổi hiển thị toàn nội dung bản dịch cho các đoạn không vừa. |
| Stop và cleanup | PASS | Dừng qua AX. Dừng qua Home cũng đạt. ADB báo MediaProjection null, không còn service, cửa sổ hoặc thread của phiên. |
| Cache và lỗi API | PASS backend | Unit test xác minh cache trong cùng phiên, tách phiên, kiểm tra ID trả về và lỗi quota 429 bằng provider kiểm thử. API thật được kiểm chứng riêng với Gemini. |
| Mất kết nối | PASS | Khi phiên capture vẫn ACTIVE, ngắt adb reverse làm Home báo lỗi backend. Khôi phục tunnel, quay lại Chrome và bản dịch tự xuất hiện trong cùng phiên. |
| Key và APK | PASS | .env bị Git bỏ qua. Quét nội dung giải nén của hai APK phát hiện 0 kết quả khớp key thực tế. Cả hai APK kiểm tra zipalign 16 KB thành công. |
| Clean capture | PASS fixture, UNVERIFIED toàn bộ app ngoài | Fixture P3.3 có đối chiếu pixel. Luồng Chrome dùng Android chia sẻ một ứng dụng và detector dấu của bong bóng AX. Chưa xuất ảnh capture trong luồng sản phẩm để đối chiếu pixel độc lập. |
| Android ARM64 thật | UNVERIFIED | Đã build APK arm64-v8a. Chưa có phiên Android Device Streaming. |

Lệnh và kết quả xác nhận từ workspace: `flutter analyze` không có lỗi, `flutter test` 7/7, `gradlew :app:testDebugUnitTest` 33 test, `npm test` 1/1 và Python 3/3. Build và cài APK debug x86_64 trên Pixel 8 x86_64 page size 16 KB thành công. Bản arm64-v8a build thành công. Hạn chế thiết bị và trường hợp chưa có bằng chứng ở trên giữ trạng thái UNVERIFIED.

Bằng chứng: [Live Inline](evidence/mvp/gutenberg-live-inline.png), [Live Floating](evidence/mvp/gutenberg-live-floating.png), [Full Screen thủ công](evidence/mvp/gutenberg-full-manual.png), [ROI](evidence/mvp/gutenberg-region-manual.png), [cleanup AX](evidence/mvp/stop-cleanup.txt), [lỗi backend giữa phiên](evidence/mvp/backend-disconnected-in-session.png), [ROI Auto đã phục hồi](evidence/mvp/gutenberg-region-auto-recovered.png), [cleanup Home](evidence/mvp/stop-home-cleanup.txt). Ảnh Live từ lượt đầu. FULL và ROI từ APK có bản sửa cho màn hình nguồn đứng yên. Giao diện cài đặt và kịch bản demo nằm trong [README](../README.md#chạy-demo-anxi-translator).

### Kiểm tra lại trang người dùng báo lỗi

Trên trang Project Gutenberg đang mở, MediaProjection đã nhận Chrome và backend đã nạp key, nhưng lúc mở menu AX chưa có bản dịch và menu không hiện tiến độ. Bản sửa giữ lệnh Dịch ngay nếu bấm trước khi OCR sẵn sàng, hiển thị trạng thái trên AX và gửi các lô tối đa 8 khối để bản dịch xuất hiện từng phần.

Cài đè APK x86_64 và xin lại quyền chia sẻ. Giữ nguyên trang, mở AX và bấm Dịch ngay đúng một lần. Menu hiện “Đang nhận diện chữ”, OCR nhận 45 khối, Gemini trả lô đầu 8 khối khoảng 2 giây sau khi OCR ghi kết quả. Cửa sổ nổi hiển thị thoại tiếng Việt trên trang đang mở. [Ảnh chạy lại](evidence/mvp/gutenberg-full-recheck.png). Flutter analyze, Flutter 7/7, Kotlin 33/33 và build debug x86_64/arm64-v8a đạt.
