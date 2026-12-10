import 'package:anxi_translator/main.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  testWidgets(
    'Home reads native preferences and requests capture only on Start',
    (tester) async {
      final calls = <String>[];
      tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
        const MethodChannel('screen_translator/native'),
        (call) async {
          calls.add(call.method);
          return {
            'mode': 'FULL',
            'display': 'INLINE',
            'permission': true,
            'active': call.method == 'startTranslation',
            'status': 'Chờ chia sẻ ứng dụng',
            'phase': 'CONSENT',
          };
        },
      );
      await tester.pumpWidget(const ScreenTranslatorApp());
      await tester.pumpAndSettle();
      expect(find.text('Tiếng Anh → Tiếng Việt'), findsOneWidget);
      expect(calls, ['productState']);
      await tester.scrollUntilVisible(find.text('Bắt đầu dịch'), 150);
      await tester.tap(find.text('Bắt đầu dịch'));
      await tester.pump();
      expect(calls.last, 'startTranslation');
      expect(find.text('Dừng dịch'), findsOneWidget);
      await tester.pumpWidget(const SizedBox());
    },
  );
}
