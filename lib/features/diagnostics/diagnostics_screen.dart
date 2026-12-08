import 'dart:async';

import 'package:flutter/material.dart';

import '../../core/native/native_bridge.dart';

class DiagnosticsScreen extends StatefulWidget {
  const DiagnosticsScreen({super.key});

  @override
  State<DiagnosticsScreen> createState() => _DiagnosticsScreenState();
}

class _DiagnosticsScreenState extends State<DiagnosticsScreen> {
  static const _bridge = NativeBridge();
  StreamSubscription<NativeActivityState>? _subscription;
  AndroidVersion? _version;
  NativeActivityState? _activity;
  int? _lastEventSequence;
  bool _loading = true;
  bool _failed = false;

  @override
  void initState() {
    super.initState();
    _connect();
  }

  Future<void> _connect() async {
    setState(() {
      _loading = true;
      _failed = false;
      _lastEventSequence = null;
    });

    try {
      await _subscription?.cancel();
      _subscription = null;
      if (!mounted) return;

      final version = await _bridge.getCapabilities();
      final activity = await _bridge.getState();
      if (!mounted) return;

      setState(() {
        _version = version;
        _activity = activity;
        _loading = false;
      });
      _subscription = _bridge.stateChanges().listen(
        _applyEvent,
        onError: (Object error) => _showFailure(),
        onDone: _showFailure,
      );
    } catch (_) {
      _showFailure();
    }
  }

  void _applyEvent(NativeActivityState activity) {
    if (!mounted || activity.sequence < _activity!.sequence) return;
    setState(() {
      _activity = activity;
      _lastEventSequence = activity.sequence;
    });
  }

  void _showFailure() {
    if (!mounted) return;
    setState(() {
      _loading = false;
      _failed = true;
    });
  }

  @override
  void dispose() {
    unawaited(_subscription?.cancel());
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Screen Translator')),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.all(24),
          children: [
            Text(
              'Chẩn đoán Android',
              style: Theme.of(context).textTheme.headlineSmall,
            ),
            const SizedBox(height: 16),
            if (_loading)
              const Center(child: CircularProgressIndicator())
            else if (_failed) ...[
              const Text('Không đọc được dữ liệu từ cầu nối Android.'),
              Align(
                alignment: Alignment.centerLeft,
                child: FilledButton(
                  onPressed: _connect,
                  child: const Text('Thử lại'),
                ),
              ),
            ] else if ((_version, _activity) case (
              final AndroidVersion version,
              final NativeActivityState activity,
            )) ...[
              Text('Android ${version.release} (API ${version.sdkInt})'),
              Text(
                activity.activityResumed
                    ? 'Activity đang hoạt động'
                    : 'Activity đang tạm dừng',
              ),
              Text(
                _lastEventSequence == null
                    ? 'Đang chờ sự kiện Android'
                    : 'Sự kiện Android #$_lastEventSequence',
              ),
            ],
          ],
        ),
      ),
    );
  }
}
