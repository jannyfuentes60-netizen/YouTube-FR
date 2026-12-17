import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'host.dart';
import 'innertube.dart';
import 'models.dart';

final hostProvider = Provider<Host>((ref) => Host.instance);
final innerTubeProvider = Provider<InnerTube>(
  (ref) => InnerTube(ref.watch(hostProvider)),
);

/// Cuenta de YouTube conectada dentro de la app (null = cargando).
final accountProvider = NotifierProvider<AccountNotifier, YtAccount?>(
  AccountNotifier.new,
);

class AccountNotifier extends Notifier<YtAccount?> {
  @override
  YtAccount? build() {
    _load();
    return null;
  }

  Future<void> _load() async {
    final host = ref.read(hostProvider);
    state = await host.cachedAccount();
    state = await host.account();
  }

  Future<void> refresh() async {
    state = await ref.read(hostProvider).account();
  }

  Future<YtAccount> captureLogin() async {
    final account = await ref.read(hostProvider).captureLogin();
    state = account;
    return account;
  }

  Future<void> disconnect() async {
    state = await ref.read(hostProvider).disconnect();
  }
}

/// Estado del reproductor nativo, en vivo.
final playerStateProvider = StreamProvider<PlayerState>((ref) {
  return ref.watch(hostProvider).playerStates;
});

/// Video actual para el mini reproductor (como el oficial al salir
/// de la página de video).
final currentVideoProvider = NotifierProvider<CurrentVideoNotifier, YtVideo?>(
  CurrentVideoNotifier.new,
);

class CurrentVideoNotifier extends Notifier<YtVideo?> {
  @override
  YtVideo? build() => null;
  void set(YtVideo? video) => state = video;
}

/// Progreso de descargas por videoId (0..1, -1 indeterminado).
final downloadProgressProvider =
    NotifierProvider<DownloadProgressNotifier, Map<String, double>>(
      DownloadProgressNotifier.new,
    );

class DownloadProgressNotifier extends Notifier<Map<String, double>> {
  @override
  Map<String, double> build() {
    final sub = ref.watch(hostProvider).downloadEvents.listen((event) {
      final id = event['videoId'] as String? ?? '';
      final status = event['status'] as String? ?? '';
      final progress = (event['progress'] as num?)?.toDouble() ?? 0;
      if (status == 'done' || status == 'error') {
        state = {...state}..remove(id);
      } else {
        state = {...state, id: progress};
      }
    });
    ref.onDispose(sub.cancel);
    return const {};
  }
}
