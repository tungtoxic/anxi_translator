enum OverlayPhase { idle, starting, active, stopping }

enum OverlayCommand {
  openOverlayPermissionSettings,
  startOverlay,
  stopOverlay,
  beginRegionSelection,
  toggleInlineOverlay,
  toggleFloatingWindow,
}

class OverlayRegion {
  const OverlayRegion(this.left, this.top, this.right, this.bottom);

  factory OverlayRegion.fromMessage(Object? message) {
    if (message case {
      'left': final double left,
      'top': final double top,
      'right': final double right,
      'bottom': final double bottom,
    }) {
      return OverlayRegion(left, top, right, bottom);
    }
    throw const FormatException('Invalid overlay region');
  }

  final double left;
  final double top;
  final double right;
  final double bottom;
}

class NativeOverlayState {
  const NativeOverlayState({
    required this.permissionGranted,
    required this.phase,
    required this.bubbleVisible,
    required this.selectorVisible,
    required this.floatingVisible,
    required this.inlineAlpha,
    required this.combinedAlpha,
    required this.maxAlpha,
    required this.roi,
    required this.error,
  });

  factory NativeOverlayState.fromMessage(Object? message) {
    if (message case {
      'permissionGranted': final bool permissionGranted,
      'phase': final String phase,
      'bubbleVisible': final bool bubbleVisible,
      'selectorVisible': final bool selectorVisible,
      'floatingVisible': final bool floatingVisible,
      'inlineAlpha': final double inlineAlpha,
      'combinedAlpha': final double combinedAlpha,
      'maxAlpha': final double maxAlpha,
      'roi': final Object? roi,
      'error': final String? error,
    }) {
      final nativePhase = switch (phase) {
        'IDLE' => OverlayPhase.idle,
        'STARTING' => OverlayPhase.starting,
        'ACTIVE' => OverlayPhase.active,
        'STOPPING' => OverlayPhase.stopping,
        _ => throw const FormatException('Invalid overlay phase'),
      };
      return NativeOverlayState(
        permissionGranted: permissionGranted,
        phase: nativePhase,
        bubbleVisible: bubbleVisible,
        selectorVisible: selectorVisible,
        floatingVisible: floatingVisible,
        inlineAlpha: inlineAlpha,
        combinedAlpha: combinedAlpha,
        maxAlpha: maxAlpha,
        roi: roi == null ? null : OverlayRegion.fromMessage(roi),
        error: error,
      );
    }
    throw const FormatException('Invalid overlay state');
  }

  final bool permissionGranted;
  final OverlayPhase phase;
  final bool bubbleVisible;
  final bool selectorVisible;
  final bool floatingVisible;
  final double inlineAlpha;
  final double combinedAlpha;
  final double maxAlpha;
  final OverlayRegion? roi;
  final String? error;
}
