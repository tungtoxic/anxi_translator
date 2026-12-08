enum CapturePhase { idle, consent, starting, active, stopping }

enum CaptureCommand { startCapture, stopCapture, requestCaptureNotifications }

class NativeCaptureState {
  const NativeCaptureState({
    required this.phase,
    required this.consent,
    required this.available,
    required this.notificationsAllowed,
    required this.session,
    required this.width,
    required this.height,
    required this.rotation,
    required this.geometryVersion,
    required this.frameCount,
    required this.pixelStride,
    required this.rowStride,
    required this.fps,
    required this.contentVisible,
    required this.fixtureReady,
    required this.mappedRoi,
    required this.evidence,
    required this.artifact,
    required this.error,
  });

  factory NativeCaptureState.fromMessage(Object message) {
    if (message case {
      'phase': final String phase,
      'consent': final String consent,
      'available': final bool available,
      'notificationsAllowed': final bool notificationsAllowed,
      'session': final String? session,
      'width': final int width,
      'height': final int height,
      'rotation': final int rotation,
      'geometryVersion': final int geometryVersion,
      'frameCount': final int frameCount,
      'pixelStride': final int pixelStride,
      'rowStride': final int rowStride,
      'fps': final double fps,
      'contentVisible': final bool? contentVisible,
      'fixtureReady': final bool fixtureReady,
      'mappedRoi': final List<Object?>? roi,
      'evidence': final String evidence,
      'artifact': final String? artifact,
      'error': final String? error,
    }) {
      return NativeCaptureState(
        phase: switch (phase) {
          'IDLE' => CapturePhase.idle,
          'CONSENT' => CapturePhase.consent,
          'STARTING' => CapturePhase.starting,
          'ACTIVE' => CapturePhase.active,
          'STOPPING' => CapturePhase.stopping,
          _ => throw const FormatException('Unknown capture phase'),
        },
        consent: consent,
        available: available,
        notificationsAllowed: notificationsAllowed,
        session: session,
        width: width,
        height: height,
        rotation: rotation,
        geometryVersion: geometryVersion,
        frameCount: frameCount,
        pixelStride: pixelStride,
        rowStride: rowStride,
        fps: fps,
        contentVisible: contentVisible,
        fixtureReady: fixtureReady,
        mappedRoi: roi?.cast<int>(),
        evidence: evidence,
        artifact: artifact,
        error: error,
      );
    }
    throw const FormatException('Invalid capture state');
  }

  final CapturePhase phase;
  final String consent;
  final bool available;
  final bool notificationsAllowed;
  final String? session;
  final int width;
  final int height;
  final int rotation;
  final int geometryVersion;
  final int frameCount;
  final int pixelStride;
  final int rowStride;
  final double fps;
  final bool? contentVisible;
  final bool fixtureReady;
  final List<int>? mappedRoi;
  final String evidence;
  final String? artifact;
  final String? error;
}
