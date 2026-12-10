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

## Kiểm thử Visual Tracking P3

1. Trong Android Studio, chạy Anxi bằng cấu hình **Flutter Debug** trên Pixel 8 ở cửa sổ riêng. Build và cài lại fixture bằng task `:p1_fixture:assembleDebug` như ở P2. Cài Anxi trước fixture để Android nhận quyền chữ ký.
2. Từ launcher của emulator, mở **Anxi P3 Novel** một lần để nó xuất hiện trong danh sách app gần đây. Quay lại Anxi, bấm **Start Tracking PoC**. Nút này bật lớp phủ nếu quyền lớp phủ đã được cấp. Trong hộp thoại Android, chọn **Share one app → Next → Anxi P3 Novel**.
3. Đợi thấy các đoạn tiếng Việt và tiêu đề dịch. Bấm **Benchmark P3** ở cuối trang và để fixture ở foreground khoảng 12 giây. Bài đo gồm đứng yên 2 giây, cuộn lên 90 px/s trong 3 giây, cuộn lên 320 px/s trong 1,25 giây, cuộn ngược 200 px/s trong 3,35 giây rồi đứng yên 2 giây.
4. Kéo bằng chuột từ giữa một đoạn đang có bản dịch để thử touch-through. Quan sát bộ đếm **Cuộn tay** của fixture. Quay lại Anxi và chọn **Stop Tracking PoC** để tắt tracker. Chọn **Stop Capture** hoặc **Stop Overlay** để kết thúc phiên chia sẻ.
5. Trong Terminal của Android Studio, đọc CSV fixture và Anxi bằng bản `adb` trong **platform-tools** của Android SDK. Dùng PowerShell 7.4+ hoặc Command Prompt để chép PNG. Chạy Python 3 để tổng hợp benchmark.

   ```powershell
   adb shell run-as com.anxitranslator.vn.anxi_translator ls files/p3-evidence
   adb exec-out run-as com.anxitranslator.vn.overlayfixture cat files/p3-ground-truth.csv > ground-truth.csv
   adb exec-out run-as com.anxitranslator.vn.anxi_translator cat files/p3-evidence/<session>/predictions.csv > predictions.csv
   python tools/p3_benchmark.py ground-truth.csv predictions.csv
   ```

PoC dùng vị trí neo và bản dịch mẫu của fixture. Mỗi phiên mới lấy bộ neo khi trang truyện còn ở vị trí ban đầu. Mở lại **Anxi P3 Novel** từ trạng thái mới nếu đã cuộn trước khi chọn chia sẻ. Xem phạm vi và kết quả từng ca trong [POC_RESULTS.md](docs/POC_RESULTS.md#kết-quả-p3--visual-tracking).

## Đo bù trễ P3.1-R

1. Dùng hai APK debug mới trên cùng Pixel 8. Ở mục **Visual Tracking P3**, bấm nút A/B/C để đổi cách render. Bấm **Start Tracking PoC** và chọn **Share one app → Anxi P3 Novel**.
2. Bấm **Benchmark P3** cho chuỗi 90, 320 và 200 px/s hoặc **Variable P3** cho bài tăng/giảm tốc và dừng. Chờ kết thúc khoảng 12 giây hoặc 9 giây rồi chép CSV theo phiên. Mỗi lần bấm ghi lại ground truth của lượt mới. Có thể về Anxi đổi chế độ rồi quay lại trang truyện trong cùng phiên chia sẻ.
3. Để giữ tải benchmark tương đương, đo khi emulator đã ổn định và không chạy screenrecord hoặc Gradle trong lúc chạy chuỗi. Lấy `ground-truth.csv` và `predictions.csv` theo hướng dẫn P3 rồi lấy thêm trace Canvas.

   ```powershell
   adb exec-out run-as com.anxitranslator.vn.anxi_translator cat files/p3-evidence/<session>/render.csv > render.csv
   python tools/p3_latency.py ground-truth.csv predictions.csv --render render.csv --mode VSYNC
   ```

   Dùng `HOLD`, `PREDICT` hoặc `VSYNC` cho A, B và C. Kết quả không có `--render` là replay offline. Xem kết quả gate trong [POC_RESULTS.md](docs/POC_RESULTS.md#kết-quả-p31-r--bù-trễ-chuyển-động-dọc).

## Đo tracking hai nhịp P3.1-R2

Trong **Visual Tracking P3**, nút chế độ đi qua A, B, C, D. **C** dùng dự đoán từ matcher 15 Hz. **D** thêm ước lượng dịch chuyển dọc 30 Hz trên cùng pipeline capture. Để so sánh, dùng cùng hai APK và phiên chia sẻ **Anxi P3 Novel**, chạy **Benchmark P3** và **Variable P3** lần lượt ở C và D. Chép CSV sau mỗi lượt vì fixture ghi lại ground truth vào cùng một file. Đợi ít nhất 12 giây cho chuỗi chuẩn và 9 giây cho chuỗi biến tốc.

Ngoài ba CSV của P3.1-R, chép `fast-motion.csv` từ thư mục phiên của app Anxi. Cột `shift_y` trong `render.csv` là độ dịch tổng mà Canvas dùng cho các ID trong `shifted_ids`. Các cột `observed_y` và `extrapolated_y` ghi hai thành phần trên mỗi lần vẽ của D. Báo cáo luôn giữ toàn bộ pha 320 px/s. Tùy chọn `--transition-ms 200` thêm thống kê chẩn đoán theo 200 ms đầu từ mẫu Canvas đầu tiên.

```powershell
adb exec-out run-as com.anxitranslator.vn.anxi_translator cat files/p3-evidence/<session>/fast-motion.csv > fast-motion.csv
python tools/p3_latency.py ground-truth.csv predictions.csv --render render.csv --fast fast-motion.csv --mode DUAL --transition-ms 200
```

Đối với C, chạy `--mode VSYNC` và bỏ `--fast`. Giữ cùng độ phân giải, alpha và trạng thái máy. Đo khi Gradle và screenrecord đã dừng. [Kết quả P3.1-R2](docs/POC_RESULTS.md#kết-quả-p31-r2--tracking-dọc-hai-nhịp)

## Kiểm thử tracking hai trục P3.2

1. Build và cài lại hai APK debug trên Pixel 8 standalone theo mục P3. Giữ cùng AVD, tắt screenrecord và đợi Gradle hoàn tất trước khi đo.
2. Dùng **Anxi P3 Novel** để đo hồi quy dọc. Chọn **D · Tracking dọc hai nhịp**, bấm **Start Tracking PoC**, xác nhận **Share one app → Next → Anxi P3 Novel** rồi chạy **Benchmark P3**. Chọn **E · Tracking hai trục** trong Flutter và chạy lại ba lượt trên cùng fixture. Chép CSV sau từng lượt.
3. Dừng phiên và mở **Anxi P3 Planar** để đưa fixture vào danh sách chọn app. Quay về Anxi, giữ Mode E, bấm **Start Tracking PoC** và xác nhận chia sẻ riêng fixture mới. Đợi tiêu đề và các đoạn tiếng Việt xuất hiện trước khi bấm benchmark.
4. Dùng **HOR** cho cuộn ngang, **DIA** cho cuộn chéo, **VAR** cho biến tốc và đổi hướng, **JUM** cho các bước nhảy X, Y và X/Y. HOR dùng 90 rồi 320 px/s, dừng gấp và trở về ở 200 px/s. DIA dùng độ lớn vận tốc tương ứng, mỗi trục khoảng 226,27 px/s ở pha vừa. VAR đổi tỉ lệ vận tốc hai trục, giảm riêng X khi Y giữ 90 px/s, dừng và đảo một trục rồi cả hai. Chờ ít nhất 13 giây mỗi lượt để hoàn tất trước khi chép ground truth.
5. Chép ground truth từ `files/p3-2-ground-truth.csv` trong fixture Planar hoặc `files/p3-ground-truth.csv` trong Novel. Dùng các lệnh trích xuất ở trên cho ba CSV của Anxi. Phân tích bằng `python tools/p3_latency.py ground-truth.csv predictions.csv --render render.csv --fast fast-motion.csv --mode DUAL_2D --transition-ms 200`. Lượt đối chứng dùng `--mode DUAL`. Dùng `p3_benchmark.py` để kiểm tra sai số precise khớp đúng frame, nhịp và độ trễ cập nhật.
6. Kéo ngang, dọc và chéo ngay trên đoạn tiếng Việt. Bộ đếm **Cuộn tay** phải tăng. Chọn ROI từ AX, kéo qua bốn mép và kiểm tra đoạn rời khung rồi quay lại. Xoay emulator và kiểm tra revision cùng việc loại overlay cũ. Chụp ảnh màn hình sau bài đo để đối chiếu với `overlay-active-input.png`. Dừng qua AX rồi kiểm tra projection, service, virtual display, window và worker theo mục P2.

Mỗi phiên lấy neo ban đầu ở vị trí gốc. Mở lại fixture ở vị trí gốc nếu đã kéo trước lúc cấp quyền. Chỉ tọa độ neo và hiệu chuẩn được gửi vào Anxi. CSV ground truth lưu riêng trong fixture, còn timing strip dùng để ghép frame trong Python.

## Đo P3.2-R

1. Build và cài Anxi debug cùng fixture từ cùng checkout. Trên Pixel 8 standalone, chọn **F · Tracking hai trục tối ưu**. Dùng Novel cho lượt dọc và Planar cho HOR, DIA, VAR và JUM. Mỗi fixture cần một phiên chia sẻ riêng.
2. Sau khi chuỗi hoàn tất, lưu CSV trước khi bấm benchmark lần nữa. Dùng `python tools/p32r_collect.py docs/evidence/p3-2-r/<lượt> --adb <adb.exe> --mode DUAL_2D_RECOVERY` và thêm `--planar` cho Planar. Collector mặc định nhắm `emulator-5554`. Chỉnh `--serial` nếu ADB báo ID khác.
3. Để đo Perfetto trong một lượt riêng, chép `tools/p32r_trace.pbtxt` vào `/data/local/tmp/anxi-p32r_trace.pbtxt` bằng ADB. Chạy lệnh dưới đây trong Terminal, sau đó bấm benchmark ngay. Khi Perfetto kết thúc, kéo trace về máy và chạy `python tools/p32r_profile.py <trace> <ground-truth.csv>` với gói Perfetto Python cài riêng.

   ```powershell
   adb -s emulator-5554 shell 'cat /data/local/tmp/anxi-p32r_trace.pbtxt | perfetto -D --txt -c - -o /data/misc/perfetto-traces/anxi-p32r.perfetto-trace'
   ```

4. Dừng Gradle và screenrecord trước các lượt định lượng. Chạy lượt tắt Perfetto để kiểm tra gate. Dùng trace có Perfetto để phân tích thời gian giữ ảnh, sao chép và matching. [Kết quả P3.2-R](docs/POC_RESULTS.md#kết-quả-p32-r)

## Thử zoom hình học P3.3

1. Build Anxi debug và `:p1_fixture:assembleDebug`, rồi cài hai APK lên Pixel 8 standalone. Mở **Anxi P3 Zoom** từ launcher để Android tạo preview **The Atlas Under Glass**.
2. Trong Anxi chọn **G · Zoom hình học**, bấm **Start Tracking PoC** và xác nhận **Share one app → Next → The Atlas Under Glass**. Bắt đầu ở 1× và đợi thấy các bản dịch mẫu.
3. Bấm **Benchmark Zoom**. Khoảng 15 giây gồm zoom lên 1,5×, đổi tâm và pan khi lên 2×, rồi thu về 1×. Thử pinch tay trên lớp dịch và kiểm tra số **Pinch** tăng. Trong cửa sổ Pixel 8 có thể giữ Ctrl để hiển thị hai điểm chạm giả lập của emulator.
4. Dùng AX chọn ROI rồi thử zoom thêm. Sau đó dùng **Dừng** trong AX và kiểm tra cleanup như P2. Chạy hồi quy Mode D với Novel theo hướng dẫn P3.1-R2.
5. Chép `files/p3-3-ground-truth.csv` từ fixture và `predictions.csv`, `render.csv` từ thư mục phiên Anxi như trên. Chạy `python tools/p33_zoom.py ground-truth.csv predictions.csv render.csv`. Mẫu mất hoặc chưa vẽ vẫn nằm trong mẫu số coverage. [Kết quả P3.3](docs/POC_RESULTS.md#kết-quả-p33--zoom-hình-học)

## Chạy demo Anxi Translator

Yêu cầu Android 14 trở lên. Dùng Pixel 8 standalone hoặc mở thư mục gốc bằng Android Studio và chạy cấu hình Flutter. Bản x86_64 dành cho Pixel 8 và bản arm64-v8a dành cho điện thoại tương thích.

```powershell
cd backend
npm ci
# Tạo .env từ .env.example nếu chưa có, rồi điền GEMINI_API_KEY bằng trình soạn thảo.
npm start
```

Mở PowerShell thứ hai ở thư mục gốc dự án.

```powershell
$adb = "D:/AndroiCODE/platform-tools/adb.exe"
& $adb -s emulator-5554 reverse tcp:8787 tcp:8787
& $adb -s emulator-5554 install -r build/app/outputs/flutter-apk/app-x86_64-debug.apk
```

- Backend mặc định lắng nghe trên laptop ở cổng 8787. Cài đặt Anxi dùng `http://127.0.0.1:8787` khi có adb reverse. Với máy thật qua USB, thay serial và dùng APK arm64-v8a. Qua mạng, cấu hình một endpoint HTTPS tin cậy.
- Kiểm tra backend bằng GET `/health`. Trường `configured: true` xác nhận key đã được nạp. Khởi động lại backend sau khi sửa `.env`. Backend gửi văn bản tới Gemini Flash-Lite. [Tài liệu model](https://aistudio.google.com/docs/models/gemini-3.5-flash-lite)
- Tạo lại APK bằng `flutter build apk --debug --target-platform android-x64,android-arm64 --split-per-abi`.
- Flutter quản lý quyền, chế độ, cách hiển thị và ngữ cảnh. Kotlin nhận MediaProjection, nhận diện chữ Latin với ML Kit trên thiết bị, bám theo tọa độ và vẽ lớp phủ. Backend Express giữ key và nhận chữ để dịch theo lô.
- Mode Live dịch tự động. Mode Toàn màn hình dịch khi bấm Dịch ngay từ AX. Mode Vùng chọn cho phép kéo khung, xác nhận rồi bấm Dịch ngay hoặc bật tự dịch. Đổi Trên dòng/Cửa sổ nổi từ Home hoặc AX.

### Kịch bản demo 3–5 phút

1. Mở một trang tiếng Anh công khai trong Chrome. Trong Anxi, kiểm tra trạng thái backend, chọn Trực tiếp và Trên dòng, bấm Bắt đầu dịch rồi chọn chia sẻ ứng dụng Chrome.
2. Đợi chữ Việt xuất hiện, cuộn chậm qua đoạn cũ rồi sang đoạn mới. Mở AX, đổi sang Cửa sổ nổi, kéo và cuộn trong cửa sổ.
3. Dùng AX chuyển chế độ sang Toàn màn hình và bấm Dịch ngay. Thử Vùng chọn với một đoạn ngắn. Dừng từ AX và xác nhận cả lớp phủ lẫn chỉ báo chia sẻ biến mất.
4. Trên máy ARM64 tương thích, lặp lại một lượt Chrome sau khi người dùng xác nhận phiên Device Streaming, nếu dùng thiết bị từ xa. Kiểm tra quyền overlay và hộp thoại chia sẻ trên thiết bị đó.

Tracking xử lý tốt hơn với nội dung dịch chuyển đều. Phóng nhanh hoặc đổi layout có thể làm mất bám và cần nhận diện lại. Diagnostics chứa các mode đo từ P3. Lịch sử và bản dịch cache có giới hạn trong phiên. Xem trạng thái xác minh trong [POC_RESULTS](docs/POC_RESULTS.md).
