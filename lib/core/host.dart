import 'package:flutter/services.dart';

import 'models.dart';

/// Puente con el host nativo Kotlin (InnerTube, escalera de
/// streams, ExoPlayer, PiP, descargas, login). Dart nunca ve
/// cookies.
class Host {
  Host._();
  static final Host instance = Host._();

  static const MethodChannel _channel = MethodChannel(
    'djfaraon.pocoyitube/host',
  );
  static const EventChannel _playerEvents = EventChannel(
    'djfaraon.pocoyitube/player-events',
  );
  static const EventChannel _downloadEvents = EventChannel(
    'djfaraon.pocoyitube/download-events',
  );

  void Function(String text)? onSharedText;
  void Function(bool inPip)? onPipChanged;

  void init() {
    _channel.setMethodCallHandler((call) async {
      switch (call.method) {
        case 'sharedText':
          final text = call.arguments as String?;
          if (text != null && text.isNotEmpty) onSharedText?.call(text);
        case 'pipChanged':
          onPipChanged?.call(call.arguments == true);
      }
      return null;
    });
  }

  Future<String> innertubePost(
    String path,
    String body, {
    bool auth = false,
  }) async {
    final result = await _channel.invokeMethod<String>('innertubePost', {
      'path': path,
      'body': body,
      'auth': auth,
    });
    return result ?? '';
  }

  Future<String> suggestions(String query) async {
    return await _channel.invokeMethod<String>('suggestions', {
          'query': query,
        }) ??
        '';
  }

  /// [maxHeight] = cap de calidad de Ajustes (1080 si es «auto»).
  /// Si la escalera de streams falla, lanza Exception con el
  /// motivo EXACTO por cliente (p. ej. «IOS: LOGIN_REQUIRED ·
  /// ANDROID: …»), sin el envoltorio PlatformException, para que
  /// Watch/Shorts lo muestren tal cual.
  Future<PlayerState> play(
    YtVideo video, {
    bool loop = false,
    int maxHeight = 1080,
  }) async {
    try {
      final map = await _channel.invokeMapMethod<dynamic, dynamic>('play', {
        'videoId': video.id,
        'title': video.title,
        'author': video.channelName,
        'thumbnail': video.thumbnailUrl,
        'loop': loop,
        'maxHeight': maxHeight,
      });
      return PlayerState.fromMap(map ?? const {});
    } on PlatformException catch (e) {
      throw Exception(e.message ?? e.code);
    }
  }

  Future<void> pause() => _channel.invokeMethod('pause');
  Future<void> resume() => _channel.invokeMethod('resume');
  Future<void> seekTo(int positionMs) =>
      _channel.invokeMethod('seekTo', {'positionMs': positionMs});
  Future<void> setSpeed(double speed) =>
      _channel.invokeMethod('setSpeed', {'speed': speed});
  Future<void> setLoop(bool loop) =>
      _channel.invokeMethod('setLoop', {'loop': loop});
  Future<void> setBackground(bool enabled) =>
      _channel.invokeMethod('setBackground', {'enabled': enabled});
  Future<void> stop() => _channel.invokeMethod('stop');

  Future<bool> enterPip() async =>
      await _channel.invokeMethod<bool>('enterPip') ?? false;

  Stream<PlayerState> get playerStates => _playerEvents
      .receiveBroadcastStream()
      .map((event) => PlayerState.fromMap(event as Map<dynamic, dynamic>));

  Stream<Map<dynamic, dynamic>> get downloadEvents => _downloadEvents
      .receiveBroadcastStream()
      .map((event) => event as Map<dynamic, dynamic>);

  Future<YtAccount> account() async {
    final map = await _channel.invokeMapMethod<dynamic, dynamic>('account');
    return YtAccount.fromMap(map);
  }

  Future<YtAccount> cachedAccount() async {
    final map = await _channel.invokeMapMethod<dynamic, dynamic>(
      'cachedAccount',
    );
    return YtAccount.fromMap(map);
  }

  Future<YtAccount> captureLogin() async {
    final map = await _channel.invokeMapMethod<dynamic, dynamic>(
      'captureLogin',
    );
    return YtAccount.fromMap(map);
  }

  Future<YtAccount> disconnect() async {
    final map = await _channel.invokeMapMethod<dynamic, dynamic>('disconnect');
    return YtAccount.fromMap(map);
  }

  Future<void> startDownload(YtVideo video) =>
      _channel.invokeMethod('startDownload', {
        'videoId': video.id,
        'title': video.title,
        'author': video.channelName,
        'thumbnail': video.thumbnailUrl,
      });

  Future<List<DownloadedVideo>> downloads() async {
    final list =
        await _channel.invokeListMethod<dynamic>('downloads') ?? const [];
    return [
      for (final item in list)
        if (item is Map) DownloadedVideo.fromMap(item),
    ];
  }

  Future<bool> deleteDownload(String videoId) async =>
      await _channel.invokeMethod<bool>('deleteDownload', {
        'videoId': videoId,
      }) ??
      false;

  Future<String?> sharedText() => _channel.invokeMethod<String>('sharedText');
}

/// Extrae el videoId de un enlace de YouTube compartido.
String? videoIdFromText(String text) {
  final trimmed = text.trim();
  final patterns = [
    RegExp(
      r'(?:youtube\.com/(?:watch\?v=|shorts/|live/|embed/)|youtu\.be/)([A-Za-z0-9_-]{11})',
    ),
    RegExp(r'^([A-Za-z0-9_-]{11})$'),
  ];
  for (final pattern in patterns) {
    final match = pattern.firstMatch(trimmed);
    if (match != null) return match.group(1);
  }
  return null;
}

bool isShortsLink(String text) => text.contains('/shorts/');
