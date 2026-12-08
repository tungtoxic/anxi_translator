import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../../core/native/capture_state.dart';
import '../../core/native/native_bridge.dart';
import '../../core/native/overlay_state.dart';
import 'capture_diagnostics.dart';
import 'overlay_diagnostics.dart';
import 'tracking_diagnostics.dart';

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
  bool _commandPending = false;
  String? _commandError;
  String? _captureError;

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
      if (_activity?.overlay?.permissionGranted !=
          activity.overlay?.permissionGranted) {
        _commandError = null;
      }
      _activity = activity;
      _lastEventSequence = activity.sequence;
    });
  }

  Future<void> _runCommand(
    Future<void> Function() command, {
    bool capture = false,
  }) async {
    setState(() {
      _commandPending = true;
      if (capture) {
        _captureError = null;
      } else {
        _commandError = null;
      }
    });
    String? error;
    try {
      await command();
    } on PlatformException catch (failure) {
      error = failure.code;
    } on MissingPluginException {
      error = 'BRIDGE_NOT_AVAILABLE';
    } finally {
      if (mounted) {
        setState(() {
          _commandPending = false;
          if (capture) {
            _captureError = error;
          } else {
            _commandError = error;
          }
        });
      }
    }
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
              if (activity.overlay case final NativeOverlayState overlay) ...[
                const SizedBox(height: 24),
                OverlayDiagnostics(
                  overlay: overlay,
                  busy: _commandPending,
                  commandError: _commandError,
                  onCommand: (command) =>
                      _runCommand(() => _bridge.overlayCommand(command)),
                ),
              ],
              if (activity.tracking case final tracking?) ...[
                const SizedBox(height: 24),
                TrackingDiagnostics(
                  tracking: tracking,
                  enabled:
                      !_commandPending &&
                      (activity.capture?.phase == CapturePhase.idle ||
                          activity.capture?.phase == CapturePhase.active),
                  commandError: _captureError,
                  onCommand: (command) => _runCommand(
                    () => _bridge.trackingCommand(command),
                    capture: true,
                  ),
                ),
              ],
              if (activity.capture case final NativeCaptureState capture) ...[
                const SizedBox(height: 24),
                CaptureDiagnostics(
                  capture: capture,
                  busy: _commandPending,
                  commandError: _captureError,
                  onCommand: (command) => _runCommand(
                    () => _bridge.captureCommand(command),
                    capture: true,
                  ),
                ),
              ],
            ],
          ],
        ),
      ),
    );
  }
}
