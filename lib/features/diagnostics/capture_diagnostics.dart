import 'package:flutter/material.dart';

import '../../core/native/capture_state.dart';

class CaptureDiagnostics extends StatelessWidget {
  const CaptureDiagnostics({
    super.key,
    required this.capture,
    required this.busy,
    required this.commandError,
    required this.onCommand,
  });

  final NativeCaptureState capture;
  final bool busy;
  final String? commandError;
  final ValueChanged<CaptureCommand> onCommand;

  @override
  Widget build(BuildContext context) {
    final canStart = capture.available && capture.phase == CapturePhase.idle;
    final canStop = switch (capture.phase) {
      CapturePhase.consent ||
      CapturePhase.starting ||
      CapturePhase.active => true,
      _ => false,
    };
    final phase = switch (capture.phase) {
      CapturePhase.idle => 'Đã dừng',
      CapturePhase.consent => 'Chờ người dùng xác nhận',
      CapturePhase.starting => 'Đang khởi động',
      CapturePhase.active => 'Đang chụp',
      CapturePhase.stopping => 'Đang dừng',
    };
    final consent = switch (capture.consent) {
      'PENDING' => 'Đang chờ',
      'ACCEPTED' => 'Đã đồng ý',
      'CANCELLED' || 'CANCEL_REQUESTED' => 'Đã hủy',
      'UNAVAILABLE' => 'Không mở được hộp thoại',
      _ => 'Chưa yêu cầu',
    };
    final visibility = switch (capture.contentVisible) {
      true => 'đang hiện',
      false => 'đã ẩn',
      null => 'chưa xác định',
    };
    final evidence = switch (capture.evidence) {
      'EXPORTING' => 'Đang lấy ba frame mới',
      'EXPORTED_FOR_REVIEW' => 'Đã lưu mẫu, chờ đối chiếu',
      'CAPTURE_NOT_CLEAN' => 'Frame chứa dấu hiệu lớp phủ',
      'CAPTURE_UNSUPPORTED' => 'Chưa lấy được mẫu từ fixture',
      'COORDINATE_MAPPING_UNCERTAIN' => 'Chưa xác định đúng vùng fixture',
      _ => 'Chưa xác minh capture sạch',
    };
    final error = commandError ?? capture.error;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          'Kiểm thử chụp màn hình P2',
          style: Theme.of(context).textTheme.titleLarge,
        ),
        Text('Capture · $phase'),
        Text('Consent · $consent'),
        Text(
          capture.available
              ? 'Hộp thoại chia sẻ màn hình khả dụng'
              : 'Thiết bị chưa cung cấp MediaProjection',
        ),
        const Text(
          'Trong hộp thoại Android, chọn chia sẻ một app và mở fixture.',
        ),
        Text(
          'Nội dung $visibility · Fixture '
          '${capture.fixtureReady ? 'đã nhận diện' : 'chưa nhận diện'}',
        ),
        Text(evidence),
        if (capture.width > 0)
          Text(
            '${capture.width}×${capture.height} px · ${capture.rotation}° · '
            'geometry #${capture.geometryVersion}',
          ),
        if (capture.frameCount > 0)
          Text(
            'Frame #${capture.frameCount} · ${capture.fps.toStringAsFixed(1)} fps · '
            'stride ${capture.pixelStride}/${capture.rowStride}',
          ),
        if (capture.mappedRoi case final List<int> roi)
          Text('ROI frame px ${roi.join(', ')}'),
        if (capture.artifact case final String artifact)
          SelectableText(artifact),
        if (capture.fixtureReady)
          const Text(
            'Bật Inline và dùng “Lưu mẫu P2” từ menu AX trên fixture.',
          ),
        if (error != null)
          Text(
            error,
            style: TextStyle(color: Theme.of(context).colorScheme.error),
          ),
        Wrap(
          spacing: 8,
          runSpacing: 4,
          children: [
            FilledButton(
              onPressed: canStart && !busy
                  ? () => onCommand(CaptureCommand.startCapture)
                  : null,
              child: const Text('Start Capture'),
            ),
            OutlinedButton(
              onPressed: canStop && !busy
                  ? () => onCommand(CaptureCommand.stopCapture)
                  : null,
              child: const Text('Stop Capture'),
            ),
            if (!capture.notificationsAllowed)
              OutlinedButton(
                onPressed: !busy
                    ? () =>
                          onCommand(CaptureCommand.requestCaptureNotifications)
                    : null,
                child: const Text('Cho phép thông báo Capture'),
              ),
          ],
        ),
      ],
    );
  }
}
