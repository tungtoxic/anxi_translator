import 'package:anxi_translator/core/native/capture_state.dart';
import 'package:anxi_translator/core/native/native_bridge.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';

const commands = MethodChannel('screen_translator/native');
const events = MethodChannel('screen_translator/events');

Map<String, Object?> snapshot(int sequence, String phase, String consent) => {
  'activityResumed': true,
  'sequence': sequence,
  'capture': {
    'phase': phase,
    'consent': consent,
    'available': true,
    'notificationsAllowed': false,
    'session': phase == 'ACTIVE' ? 'fixture-session' : null,
    'width': 1080,
    'height': 2100,
    'rotation': 0,
    'geometryVersion': sequence,
    'frameCount': 4,
    'pixelStride': 4,
    'rowStride': 4352,
    'fps': 3.0,
    'contentVisible': phase == 'ACTIVE',
    'fixtureReady': false,
    'mappedRoi': null,
    'evidence': 'UNVERIFIED',
    'artifact': null,
    'error': null,
  },
};

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  test(
    'Reads lifecycle metrics without assuming consent or cleanliness',
    () async {
      final messenger =
          TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
      messenger.setMockMethodCallHandler(
        commands,
        (_) async => snapshot(1, 'IDLE', 'CANCELLED'),
      );
      const bridge = NativeBridge();
      final rejected = await bridge.getState();
      expect(rejected.capture?.phase, CapturePhase.idle);
      expect(rejected.capture?.consent, 'CANCELLED');
      expect(rejected.capture?.evidence, 'UNVERIFIED');
      messenger.setMockMethodCallHandler(
        commands,
        (_) async => snapshot(2, 'ACTIVE', 'ACCEPTED'),
      );
      final active = await bridge.getState();
      expect(active.capture?.phase, CapturePhase.active);
      expect(active.capture?.rowStride, 4352);
      expect(active.capture?.geometryVersion, 2);
      expect(active.capture?.evidence, 'UNVERIFIED');
    },
  );

  test(
    'Repeated start errors are returned and Stop has no consent token',
    () async {
      final messenger =
          TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
      final calls = <String>[];
      messenger.setMockMethodCallHandler(commands, (call) async {
        calls.add(call.method);
        expect(call.arguments, isNull);
        if (call.method == 'startCapture' && calls.length == 2) {
          throw PlatformException(code: 'INVALID_CAPTURE_STATE');
        }
        return null;
      });
      const bridge = NativeBridge();
      await bridge.captureCommand(CaptureCommand.startCapture);
      await expectLater(
        bridge.captureCommand(CaptureCommand.startCapture),
        throwsA(
          isA<PlatformException>().having(
            (error) => error.code,
            'code',
            'INVALID_CAPTURE_STATE',
          ),
        ),
      );
      await bridge.captureCommand(CaptureCommand.stopCapture);
      expect(calls, ['startCapture', 'startCapture', 'stopCapture']);
    },
  );

  test(
    'Delivers geometry invalidation through a new native snapshot',
    () async {
      final messenger =
          TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
      messenger.setMockMethodCallHandler(events, (_) async => null);
      const bridge = NativeBridge();
      final received = bridge.stateChanges().first;
      final revised = snapshot(9, 'ACTIVE', 'ACCEPTED');
      await messenger.handlePlatformMessage(
        events.name,
        events.codec.encodeSuccessEnvelope({
          'type': 'stateChanged',
          'payload': revised,
        }),
        null,
      );
      final capture = (await received).capture;
      expect(capture?.geometryVersion, 9);
      expect(capture?.mappedRoi, isNull);
    },
  );
}
