# Prompt khởi động dành cho Codex / ChatGPT coding agent

Bạn là coding agent triển khai dự án Screen Translator của nhóm tôi cho môn PRM393. Tôi đang sử dụng Android Studio, không dùng VS Code làm IDE chính. Hãy đọc đầy đủ `PROJECT_SPEC.md` và `AGENTS.md` trong thư mục gốc trước khi sửa code. Đây là yêu cầu sản phẩm và quy tắc làm việc của dự án.

Dự án Flutter + Kotlin Native-first Hybrid, Android 14+ (minSdk 34). Không chuyển sang Full Native hoặc Flutter-first. Flutter đảm nhiệm UI/state/settings/context, Kotlin đảm nhiệm MediaProjection, OCR, tracking, translation pipeline và overlay. Yêu cầu touch-through và bản dịch bám theo chữ khi cuộn/zoom là cốt lõi, không tự ý bỏ.

**Nhiệm vụ lần này chỉ là P0 — Project Initialization.**

1. Kiểm tra repo hiện tại, các file cấu hình, namespace, Flutter SDK, Android SDK, git status. Nếu đã có Flutter project thì dùng tiếp, không tạo đè. Nếu chưa có, khởi tạo Flutter Android với Kotlin ở thư mục phù hợp.
2. Thiết lập minSdk = 34, giữ các phiên bản SDK/Gradle tương thích và không nâng/hạ vô cớ.
3. Tạo màn Flutter tối thiểu để gọi native Kotlin qua MethodChannel và hiển thị phiên bản Android/API thật cùng trạng thái bridge; dựng nền EventChannel cho state nếu cần. Không hardcode kết quả.
4. Chạy format/analyze/tests/build trong môi trường hiện có. Nếu không truy cập được emulator Pixel 8 của tôi, hãy ghi rõ chưa kiểm thử runtime và đưa các bước chạy trong Android Studio để tôi xác nhận.
5. Báo những file đã thay đổi, lệnh đã chạy, kết quả thực tế, lỗi còn lại và tiêu chí P0 đã/chưa đạt. Tạo README và docs kết quả ngắn nếu cần.

Không viết Overlay, OCR, Capture, AI hoặc Tracking ở lần này. Không cài thêm thư viện nếu không cần cho P0. Không tự ý thay đổi yêu cầu sản phẩm. Không đánh dấu hoàn thành khi chưa có bằng chứng. Sau khi P0 xong, dừng để tôi kiểm tra trước khi chuyển P1.
