import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../diagnostics/diagnostics_screen.dart';

const _channel = MethodChannel('screen_translator/native');
const modes = {
  'FULL': 'Toàn màn hình',
  'REGION': 'Vùng chọn',
  'LIVE': 'Trực tiếp',
};

class TranslationHome extends StatefulWidget {
  const TranslationHome({super.key});
  @override
  State<TranslationHome> createState() => _HomeState();
}

class _HomeState extends State<TranslationHome> {
  Map<String, dynamic> state = {};
  Timer? timer;
  bool busy = false;
  String? error;
  String connection = 'Chưa kiểm tra';
  @override
  void initState() {
    super.initState();
    refresh();
    timer = Timer.periodic(const Duration(seconds: 1), (_) => refresh());
  }

  Future<void> refresh() async {
    if (busy) return;
    try {
      final next = await _channel.invokeMapMethod<String, dynamic>(
        'productState',
      );
      if (mounted && !busy && next != null) setState(() => state = next);
    } on PlatformException catch (e) {
      if (mounted) setState(() => error = e.code);
    }
  }

  Future<void> command(String name, [Map<String, Object?>? args]) async {
    if (busy) return;
    setState(() {
      busy = true;
      error = null;
    });
    try {
      final next = await _channel.invokeMapMethod<String, dynamic>(name, args);
      if (mounted && next != null) setState(() => state = next);
    } on PlatformException catch (e) {
      if (mounted) {
        setState(
          () => error = e.code == 'OVERLAY_PERMISSION_DENIED'
              ? 'Cần cấp quyền hiển thị trên ứng dụng khác.'
              : 'Không thể thực hiện (${e.code}).',
        );
      }
    } finally {
      if (mounted) setState(() => busy = false);
    }
  }

  Future<void> health() async {
    final client = HttpClient()..connectionTimeout = const Duration(seconds: 4);
    try {
      final req = await client.getUrl(Uri.parse('${state['endpoint']}/health'));
      final res = await req.close().timeout(const Duration(seconds: 5));
      final body = jsonDecode(
        await utf8.decoder.bind(res).join().timeout(const Duration(seconds: 5)),
      );
      if (mounted) {
        setState(
          () => connection = body['configured'] == true
              ? 'Backend đã cấu hình Gemini'
              : 'Backend hoạt động · thiếu Gemini key',
        );
      }
    } catch (_) {
      if (mounted) setState(() => connection = 'Không kết nối được backend');
    } finally {
      client.close(force: true);
    }
  }

  Future<void> settings() async {
    final changed = await Navigator.of(context).push<Map<String, Object?>>(
      MaterialPageRoute(builder: (_) => TranslationSettings(state)),
    );
    if (changed != null) {
      await command('saveOptions', changed);
      await health();
    }
  }

  @override
  void dispose() {
    timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final active = state['active'] == true;
    final mode = state['mode'] as String? ?? 'FULL';
    final permission = state['permission'] == true;
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(
        title: const Text('Anxi Translator'),
        actions: [
          IconButton(
            tooltip: 'Cài đặt',
            onPressed: settings,
            icon: const Icon(Icons.tune),
          ),
          PopupMenuButton<String>(
            onSelected: (_) => Navigator.of(context).push(
              MaterialPageRoute(builder: (_) => const DiagnosticsScreen()),
            ),
            itemBuilder: (_) => [
              const PopupMenuItem(
                value: 'dev',
                child: Text('Developer · chẩn đoán'),
              ),
            ],
          ),
        ],
      ),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.all(20),
          children: [
            Container(
              decoration: BoxDecoration(
                color: const Color(0xff124c47),
                borderRadius: BorderRadius.circular(22),
              ),
              padding: const EdgeInsets.all(24),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Icon(
                    Icons.translate,
                    color: Color(0xffc6f5d0),
                    size: 32,
                  ),
                  const SizedBox(height: 18),
                  Text(
                    'Tiếng Anh → Tiếng Việt',
                    style: theme.textTheme.headlineSmall?.copyWith(
                      color: Colors.white,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 8),
                  Text(
                    active
                        ? state['status'] ?? 'Đang khởi động'
                        : 'Chọn ứng dụng để bắt đầu đọc bản dịch.',
                    style: const TextStyle(color: Colors.white),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 22),
            DropdownButtonFormField<String>(
              initialValue: mode,
              key: ValueKey(mode),
              decoration: const InputDecoration(
                labelText: 'Chế độ dịch',
                border: OutlineInputBorder(),
              ),
              items: modes.entries
                  .map(
                    (e) => DropdownMenuItem(value: e.key, child: Text(e.value)),
                  )
                  .toList(),
              onChanged: (v) => command('saveOptions', {'mode': v}),
            ),
            if (mode == 'REGION')
              SwitchListTile(
                title: const Text('Tự dịch trong vùng chọn'),
                value: state['auto'] == true,
                onChanged: (v) => command('saveOptions', {'auto': v}),
              ),
            const SizedBox(height: 12),
            SegmentedButton<String>(
              segments: const [
                ButtonSegment(value: 'INLINE', label: Text('Trên dòng')),
                ButtonSegment(value: 'FLOATING', label: Text('Cửa sổ nổi')),
              ],
              selected: {state['display'] as String? ?? 'INLINE'},
              onSelectionChanged: (v) =>
                  command('saveOptions', {'display': v.first}),
            ),
            const SizedBox(height: 14),
            Text(
              mode == 'LIVE'
                  ? 'Tự dịch khi xuất hiện nội dung mới.'
                  : mode == 'REGION'
                  ? 'Mở AX để chọn vùng rồi bấm Dịch ngay.'
                  : 'Mở AX trên ứng dụng nguồn rồi bấm Dịch ngay.',
            ),
            const Divider(height: 32),
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: Icon(
                permission ? Icons.check_circle_outline : Icons.layers_outlined,
              ),
              title: const Text('Quyền lớp phủ'),
              subtitle: Text(
                permission ? 'Đã cấp' : 'Chọn Anxi Translator và bật quyền',
              ),
              trailing: permission
                  ? null
                  : TextButton(
                      onPressed: () => command('overlaySettings'),
                      child: const Text('Cấp quyền'),
                    ),
            ),
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: const Icon(Icons.cast),
              title: const Text('Chia sẻ màn hình'),
              subtitle: Text(
                active
                    ? 'Android · ${state['phase']}'
                    : 'Khi bắt đầu, chọn chia sẻ một ứng dụng.',
              ),
            ),
            ListTile(
              contentPadding: EdgeInsets.zero,
              leading: const Icon(Icons.cloud_outlined),
              title: Text(connection),
              trailing: IconButton(
                onPressed: health,
                tooltip: 'Kiểm tra backend',
                icon: const Icon(Icons.refresh),
              ),
            ),
            if (error != null || state['error'] != null)
              Text(
                error ?? state['error'],
                style: TextStyle(color: theme.colorScheme.error),
              ),
            FilledButton.icon(
              onPressed: busy
                  ? null
                  : () => command(
                      active ? 'stopTranslation' : 'startTranslation',
                    ),
              icon: Icon(active ? Icons.stop : Icons.play_arrow),
              label: Text(active ? 'Dừng dịch' : 'Bắt đầu dịch'),
            ),
            const SizedBox(height: 12),
            const Text(
              'OCR chạy trên thiết bị. Nội dung chữ cần dịch và ngữ cảnh được gửi qua backend tới Gemini.',
            ),
          ],
        ),
      ),
    );
  }
}

class TranslationSettings extends StatefulWidget {
  final Map<String, dynamic> value;
  const TranslationSettings(this.value, {super.key});
  @override
  State<TranslationSettings> createState() => _SettingsState();
}

class _SettingsState extends State<TranslationSettings> {
  late final endpoint = TextEditingController(text: widget.value['endpoint']);
  late final notes = TextEditingController(text: widget.value['context']);
  late String mode = widget.value['contextMode'] ?? 'AUTO';
  final form = GlobalKey<FormState>();
  @override
  void dispose() {
    endpoint.dispose();
    notes.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => Scaffold(
    appBar: AppBar(title: const Text('Cài đặt')),
    body: Form(
      key: form,
      child: ListView(
        padding: const EdgeInsets.all(20),
        children: [
          TextFormField(
            controller: endpoint,
            decoration: const InputDecoration(
              labelText: 'Địa chỉ backend',
              helperText: 'USB dùng adb reverse và http://127.0.0.1:8787.',
            ),
            validator: (v) {
              final u = Uri.tryParse(v?.trim() ?? '');
              return u != null &&
                      u.host.isNotEmpty &&
                      (u.scheme == 'https' ||
                          u.scheme == 'http' &&
                              [
                                '127.0.0.1',
                                'localhost',
                                '10.0.2.2',
                              ].contains(u.host))
                  ? null
                  : 'Nhập HTTPS hoặc địa chỉ loopback cho demo.';
            },
          ),
          const SizedBox(height: 20),
          DropdownButtonFormField(
            initialValue: mode,
            decoration: const InputDecoration(labelText: 'Ngữ cảnh dịch'),
            items: const [
              DropdownMenuItem(value: 'AUTO', child: Text('Lịch sử tự động')),
              DropdownMenuItem(value: 'MANUAL', child: Text('Thủ công')),
              DropdownMenuItem(value: 'COMBINED', child: Text('Kết hợp')),
            ],
            onChanged: (v) => setState(() => mode = v!),
          ),
          if (mode != 'AUTO')
            TextFormField(
              controller: notes,
              maxLength: 1200,
              maxLines: 4,
              decoration: const InputDecoration(
                labelText: 'Tên truyện, xưng hô và thuật ngữ',
              ),
            ),
          const SizedBox(height: 24),
          FilledButton(
            onPressed: () {
              if (form.currentState!.validate()) {
                Navigator.pop(context, {
                  'endpoint': endpoint.text.trim(),
                  'contextMode': mode,
                  'context': notes.text,
                });
              }
            },
            child: const Text('Lưu cài đặt'),
          ),
        ],
      ),
    ),
  );
}
