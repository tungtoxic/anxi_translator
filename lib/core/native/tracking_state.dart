enum TrackingCommand { startTracking, stopTracking, cycleTrackingRenderMode }

class NativeTrackingState {
  const NativeTrackingState({
    required this.state,
    required this.algorithm,
    required this.fps,
    required this.active,
    required this.reacquiring,
    required this.lost,
    required this.revision,
    required this.processingMs,
    required this.benchmark,
    this.renderMode = 'HOLD',
    required this.error,
  });

  factory NativeTrackingState.fromMessage(Object message) {
    if (message case {
      'state': final String state,
      'algorithm': final String algorithm,
      'fps': final double fps,
      'active': final int active,
      'reacquiring': final int reacquiring,
      'lost': final int lost,
      'revision': final int revision,
      'processingMs': final double processingMs,
      'benchmark': final String benchmark,
      'error': final String? error,
    }) {
      return NativeTrackingState(
        state: state,
        algorithm: algorithm,
        fps: fps,
        active: active,
        reacquiring: reacquiring,
        lost: lost,
        revision: revision,
        processingMs: processingMs,
        benchmark: benchmark,
        renderMode: switch (message['renderMode']) {
          final String mode => mode,
          _ => 'HOLD',
        },
        error: error,
      );
    }
    throw const FormatException('Invalid tracking state');
  }

  final String state;
  final String algorithm;
  final double fps;
  final int active;
  final int reacquiring;
  final int lost;
  final int revision;
  final double processingMs;
  final String benchmark;
  final String renderMode;
  final String? error;
}
