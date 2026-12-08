import 'package:anxi_translator/main.dart';
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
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

    await tester.pumpWidget(const ScreenTranslatorApp());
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

    await tester.pumpWidget(const ScreenTranslatorApp());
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
}
