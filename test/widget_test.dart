import 'package:anxi_translator/features/diagnostics/diagnostics_screen.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';

const _commands = MethodChannel('screen_translator/native');
const _events = MethodChannel('screen_translator/events');

void main() {
  testWidgets('Loads the native snapshot and renders activity updates', (
    tester,
  ) async {
    final messenger = tester.binding.defaultBinaryMessenger;
    final methodCalls = <String>[];
    final eventCalls = <String>[];
    messenger.setMockMethodCallHandler(_commands, (call) async {
      methodCalls.add(call.method);
      expect(call.arguments, isNull);
      return switch (call.method) {
        'getCapabilities' => {'release': '14', 'sdkInt': 34},
        'getState' => {'activityResumed': false, 'sequence': 2},
        _ => throw MissingPluginException(call.method),
      };
    });
    messenger.setMockMethodCallHandler(_events, (call) async {
      eventCalls.add(call.method);
      return null;
    });

    await tester.pumpWidget(const MaterialApp(home: DiagnosticsScreen()));
    await tester.pumpAndSettle();

    expect(methodCalls, ['getCapabilities', 'getState']);
    expect(eventCalls, ['listen']);
    expect(find.text('Android 14 (API 34)'), findsOneWidget);
    expect(find.text('Activity đang tạm dừng'), findsOneWidget);
    expect(find.text('Đang chờ sự kiện Android'), findsOneWidget);

    Future<void> sendActivityEvent(bool resumed, int sequence) async {
      await messenger.handlePlatformMessage(
        _events.name,
        _events.codec.encodeSuccessEnvelope({
          'type': 'stateChanged',
          'sequence': sequence,
          'payload': {'activityResumed': resumed, 'sequence': sequence},
        }),
        null,
      );
      await tester.pump();
    }

    await sendActivityEvent(true, 3);
    expect(find.text('Activity đang hoạt động'), findsOneWidget);
    expect(find.text('Sự kiện Android #3'), findsOneWidget);

    await sendActivityEvent(false, 1);
    expect(find.text('Activity đang hoạt động'), findsOneWidget);
    expect(find.text('Sự kiện Android #3'), findsOneWidget);

    await sendActivityEvent(false, 4);
    expect(find.text('Activity đang tạm dừng'), findsOneWidget);
    expect(find.text('Sự kiện Android #4'), findsOneWidget);

    await tester.pumpWidget(const SizedBox.shrink());
    expect(eventCalls, ['listen', 'cancel']);
  });

  testWidgets('Shows a bridge error and retries successfully', (tester) async {
    final messenger = tester.binding.defaultBinaryMessenger;
    var fail = true;
    messenger.setMockMethodCallHandler(_commands, (call) async {
      return switch (call.method) {
        'getCapabilities' => fail ? null : {'release': '17', 'sdkInt': 37},
        'getState' => {'activityResumed': true, 'sequence': 1},
        _ => throw MissingPluginException(call.method),
      };
    });
    messenger.setMockMethodCallHandler(_events, (_) async => null);

    await tester.pumpWidget(const MaterialApp(home: DiagnosticsScreen()));
    await tester.pumpAndSettle();
    expect(
      find.text('Không đọc được dữ liệu từ cầu nối Android.'),
      findsOneWidget,
    );
    expect(find.text('Android 17 (API 37)'), findsNothing);

    fail = false;
    await tester.tap(find.text('Thử lại'));
    await tester.pumpAndSettle();
    expect(find.text('Android 17 (API 37)'), findsOneWidget);
    expect(find.text('Activity đang hoạt động'), findsOneWidget);
    expect(find.text('Thử lại'), findsNothing);
  });

  testWidgets(
    'Shows native overlay status and sends only user-selected commands',
    (tester) async {
      final messenger = tester.binding.defaultBinaryMessenger;
      Map<String, Object?> snapshot({
        required int sequence,
        required bool granted,
        String phase = 'IDLE',
        double alpha = 0,
        Map<String, double>? roi,
      }) => {
        'activityResumed': true,
        'sequence': sequence,
        'overlay': {
          'permissionGranted': granted,
          'phase': phase,
          'bubbleVisible': phase == 'ACTIVE',
          'selectorVisible': false,
          'floatingVisible': false,
          'inlineAlpha': alpha,
          'combinedAlpha': alpha,
          'maxAlpha': 0.8,
          'roi': roi,
          'error': null,
        },
      };
      final commands = <String>[];
      var granted = false;
      messenger.setMockMethodCallHandler(_commands, (call) async {
        commands.add(call.method);
        return switch (call.method) {
          'getCapabilities' => {'release': '17', 'sdkInt': 37},
          'getState' => snapshot(sequence: 1, granted: false),
          'startOverlay' when !granted => throw PlatformException(
            code: 'OVERLAY_PERMISSION_DENIED',
          ),
          'startOverlay' ||
          'stopOverlay' ||
          'openOverlayPermissionSettings' => null,
          _ => throw MissingPluginException(call.method),
        };
      });
      messenger.setMockMethodCallHandler(_events, (_) async => null);

      Future<void> sendEvent(String type, Map<String, Object?> state) async {
        await messenger.handlePlatformMessage(
          _events.name,
          _events.codec.encodeSuccessEnvelope({
            'type': type,
            'sequence': state['sequence'],
            'payload': state,
          }),
          null,
        );
        await tester.pump();
      }

      await tester.pumpWidget(const MaterialApp(home: DiagnosticsScreen()));
      await tester.pumpAndSettle();
      expect(find.text('Chưa cấp quyền lớp phủ'), findsOneWidget);
      await tester.tap(find.text('Start Overlay'));
      await tester.pumpAndSettle();
      expect(
        find.text('Android chưa cho phép hiển thị lớp phủ.'),
        findsOneWidget,
      );
      await tester.tap(find.text('Mở cài đặt quyền'));
      await tester.pumpAndSettle();

      granted = true;
      await sendEvent(
        'permissionsChanged',
        snapshot(sequence: 2, granted: true),
      );
      expect(find.text('Quyền lớp phủ đã cấp'), findsOneWidget);
      expect(
        find.text('Android chưa cho phép hiển thị lớp phủ.'),
        findsNothing,
      );
      await tester.tap(find.text('Start Overlay'));
      await tester.pumpAndSettle();
      await sendEvent(
        'roiChanged',
        snapshot(
          sequence: 3,
          granted: true,
          phase: 'ACTIVE',
          alpha: 0.62,
          roi: {'left': 0.1, 'top': 0.2, 'right': 0.8, 'bottom': 0.7},
        ),
      );
      expect(find.text('Bong bóng đang hiện'), findsOneWidget);
      expect(
        find.text('Alpha inline 0.62 · kết hợp 0.62 · ngưỡng 0.80'),
        findsOneWidget,
      );
      expect(
        find.text('Vùng chọn (0–1) 0.10, 0.20 → 0.80, 0.70'),
        findsOneWidget,
      );
      await tester.tap(find.text('Stop Overlay'));
      await tester.pumpAndSettle();
      expect(commands, [
        'getCapabilities',
        'getState',
        'startOverlay',
        'openOverlayPermissionSettings',
        'startOverlay',
        'stopOverlay',
      ]);
    },
  );
}
