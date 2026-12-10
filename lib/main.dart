import 'package:flutter/material.dart';

import 'features/translation/home.dart';

void main() {
  runApp(const ScreenTranslatorApp());
}

class ScreenTranslatorApp extends StatelessWidget {
  const ScreenTranslatorApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'Screen Translator',
      theme: ThemeData(colorSchemeSeed: Colors.teal),
      home: const TranslationHome(),
    );
  }
}
