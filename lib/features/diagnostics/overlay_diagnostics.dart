import 'package:flutter/material.dart';

import '../../core/native/overlay_state.dart';

class OverlayDiagnostics extends StatelessWidget {
  const OverlayDiagnostics({
    super.key,
    required this.overlay,
    required this.busy,
    required this.commandError,
    required this.onCommand,
  });

  final NativeOverlayState overlay;
  final bool busy;
  final String? commandError;
  final ValueChanged<OverlayCommand> onCommand;

  @override
  Widget build(BuildContext context) {
    final active = overlay.phase == OverlayPhase.active;
    final starting = overlay.phase == OverlayPhase.starting;
    final canPreview = !busy && active && !overlay.selectorVisible;
    final selected = overlay.roi;
    final phaseLabel = switch (overlay.phase) {
      OverlayPhase.idle => 'Đã dừng',
      OverlayPhase.starting => 'Đang khởi động',
      OverlayPhase.active => 'Đang chạy',
      OverlayPhase.stopping => 'Đang dừng',
    };
    final error = commandError ?? overlay.error;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          'Kiểm thử lớp phủ P1',
          style: Theme.of(context).textTheme.titleLarge,
        ),
        Text(
          overlay.permissionGranted
              ? 'Quyền lớp phủ đã cấp'
              : 'Chưa cấp quyền lớp phủ',
        ),
        Text('Overlay · $phaseLabel'),
        if (overlay.bubbleVisible) const Text('Bong bóng đang hiện'),
        if (overlay.selectorVisible) const Text('Đang chọn vùng'),
        if (overlay.floatingVisible) const Text('Cửa sổ nổi đang hiện'),
        Text(
          'Alpha inline ${overlay.inlineAlpha.toStringAsFixed(2)} · '
          'kết hợp ${overlay.combinedAlpha.toStringAsFixed(2)} · '
          'ngưỡng ${overlay.maxAlpha.toStringAsFixed(2)}',
        ),
        if (selected != null)
          Text(
            'Vùng chọn (0–1) ${selected.left.toStringAsFixed(2)}, '
            '${selected.top.toStringAsFixed(2)} → ${selected.right.toStringAsFixed(2)}, '
            '${selected.bottom.toStringAsFixed(2)}',
          ),
        if (error != null)
          Text(switch (error) {
            'OVERLAY_PERMISSION_DENIED' =>
              'Android chưa cho phép hiển thị lớp phủ.',
            'INVALID_STATE' => 'Hãy hoàn tất thao tác hiện tại trước.',
            'OVERLAY_START_FAILED' => 'Không khởi động được dịch vụ lớp phủ.',
            'OVERLAY_WINDOW_FAILED' =>
              'Android không thêm hoặc cập nhật được cửa sổ.',
            _ => 'Không thực hiện được lệnh lớp phủ ($error).',
          }, style: TextStyle(color: Theme.of(context).colorScheme.error)),
        Wrap(
          spacing: 8,
          runSpacing: 4,
          children: [
            OutlinedButton(
              onPressed: busy
                  ? null
                  : () =>
                        onCommand(OverlayCommand.openOverlayPermissionSettings),
              child: const Text('Mở cài đặt quyền'),
            ),
            FilledButton(
              onPressed: !busy && overlay.phase == OverlayPhase.idle
                  ? () => onCommand(OverlayCommand.startOverlay)
                  : null,
              child: const Text('Start Overlay'),
            ),
            OutlinedButton(
              onPressed: !busy && (active || starting)
                  ? () => onCommand(OverlayCommand.stopOverlay)
                  : null,
              child: const Text('Stop Overlay'),
            ),
            OutlinedButton(
              onPressed: canPreview
                  ? () => onCommand(OverlayCommand.beginRegionSelection)
                  : null,
              child: const Text('Chọn vùng'),
            ),
            OutlinedButton(
              onPressed: canPreview
                  ? () => onCommand(OverlayCommand.toggleInlineOverlay)
                  : null,
              child: Text(
                overlay.inlineAlpha > 0 ? 'Tắt inline' : 'Inline giả lập',
              ),
            ),
            OutlinedButton(
              onPressed: canPreview
                  ? () => onCommand(OverlayCommand.toggleFloatingWindow)
                  : null,
              child: Text(
                overlay.floatingVisible ? 'Tắt cửa sổ nổi' : 'Cửa sổ nổi',
              ),
            ),
          ],
        ),
      ],
    );
  }
}
