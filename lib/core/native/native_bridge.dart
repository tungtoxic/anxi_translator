import 'package:flutter/services.dart';

import 'overlay_state.dart';

class AndroidVersion {
  const AndroidVersion({required this.release, required this.sdkInt});

  factory AndroidVersion.fromMessage(Object? message) {
    if (message case {
      'release': final String release,
      'sdkInt': final int sdk,
    }) {
      return AndroidVersion(release: release, sdkInt: sdk);
    }
    throw const FormatException('Invalid Android version');
  }

  final String release;
  final int sdkInt;
}

class NativeActivityState {
  const NativeActivityState({
    required this.activityResumed,
    required this.sequence,
    this.overlay,
  });

  factory NativeActivityState.fromMessage(Object? message) {
    if (message case {
      'activityResumed': final bool resumed,
      'sequence': final int sequence,
    }) {
      final overlay = message['overlay'];
      return NativeActivityState(
        activityResumed: resumed,
        sequence: sequence,
        overlay: overlay == null
            ? null
            : NativeOverlayState.fromMessage(overlay),
      );
    }
    throw const FormatException('Invalid native activity state');
  }

  final bool activityResumed;
  final int sequence;
  final NativeOverlayState? overlay;
}

class NativeBridge {
  const NativeBridge();

  static const _commands = MethodChannel('screen_translator/native');
  static const _events = EventChannel('screen_translator/events');

  Future<AndroidVersion> getCapabilities() async {
    return AndroidVersion.fromMessage(
      await _commands.invokeMethod<Object?>('getCapabilities'),
    );
  }

  Future<NativeActivityState> getState() async {
    return NativeActivityState.fromMessage(
      await _commands.invokeMethod<Object?>('getState'),
    );
  }

  Stream<NativeActivityState> stateChanges() {
    return _events.receiveBroadcastStream().map((event) {
      if (event case {
        'type': 'stateChanged' || 'permissionsChanged' || 'roiChanged',
        'payload': final Object? state,
      }) {
        return NativeActivityState.fromMessage(state);
      }
      throw const FormatException('Invalid native state event');
    });
  }

  Future<void> overlayCommand(OverlayCommand command) {
    return _commands.invokeMethod<void>(command.name);
  }
}
