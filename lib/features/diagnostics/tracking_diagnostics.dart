import 'package:flutter/material.dart';

import '../../core/native/tracking_state.dart';

class TrackingDiagnostics extends StatelessWidget {
  const TrackingDiagnostics({
    super.key,
    required this.tracking,
    required this.enabled,
    required this.commandError,
    required this.onCommand,
  });

  final NativeTrackingState tracking;
  final bool enabled;
  final String? commandError;
  final ValueChanged<TrackingCommand> onCommand;

  @override
  Widget build(BuildContext context) {
    final running = tracking.state != 'IDLE';
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          'Visual Tracking P3',
          style: Theme.of(context).textTheme.titleLarge,
        ),
        Text(tracking.algorithm),
        Text(
          '${tracking.state} · ${tracking.fps.toStringAsFixed(1)} fps · '
          '${tracking.processingMs.toStringAsFixed(1)} ms xử lý',
        ),
        Text(
          'Bám ${tracking.active} · Tìm lại ${tracking.reacquiring} · '
          'Mất ${tracking.lost} · Geometry #${tracking.revision}',
        ),
        Text('Benchmark · ${tracking.benchmark}'),
        OutlinedButton(
          onPressed: enabled
              ? () => onCommand(TrackingCommand.cycleTrackingRenderMode)
              : null,
          child: Text(switch (tracking.renderMode) {
            'PREDICT' => 'B · Dự đoán theo frame',
            'VSYNC' => 'C · Dự đoán theo nhịp màn hình',
            'DUAL' => 'D · Tracking dọc hai nhịp',
            'DUAL_2D' => 'E · Tracking hai trục',
            'DUAL_2D_RECOVERY' => 'F · Tracking hai trục tối ưu',
            'GEOMETRIC_ZOOM' => 'G · Zoom hình học',
            _ => 'A · Giữ vị trí theo frame',
          }),
        ),
        if ((commandError ?? tracking.error) case final String error)
          Text(
            error,
            style: TextStyle(color: Theme.of(context).colorScheme.error),
          ),
        FilledButton(
          onPressed: enabled
              ? () => onCommand(
                  running
                      ? TrackingCommand.stopTracking
                      : TrackingCommand.startTracking,
                )
              : null,
          child: Text(running ? 'Stop Tracking PoC' : 'Start Tracking PoC'),
        ),
      ],
    );
  }
}
