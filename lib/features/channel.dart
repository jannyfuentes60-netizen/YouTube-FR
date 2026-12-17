import 'package:cached_network_image/cached_network_image.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/app_providers.dart';
import '../core/innertube.dart';
import '../core/yt_theme.dart';
import '../widgets/nav.dart';
import '../widgets/yt_widgets.dart';

/// Página de canal como la oficial: banner, avatar, nombre, handle,
/// suscriptores, Suscribirse y sus videos.
class ChannelPage extends ConsumerStatefulWidget {
  const ChannelPage({super.key, required this.channelId, this.name});
  final String channelId;
  final String? name;

  @override
  ConsumerState<ChannelPage> createState() => _ChannelPageState();
}

class _ChannelPageState extends ConsumerState<ChannelPage> {
  YtChannelPage? _channel;
  Object? _error;
  bool? _subscribed;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    try {
      final account = ref.read(accountProvider);
      final channel = await ref
          .read(innerTubeProvider)
          .channel(widget.channelId, auth: account?.connected == true);
      if (!mounted) return;
      setState(() {
        _channel = channel;
        _subscribed = channel.subscribed;
      });
    } catch (e) {
      if (!mounted) return;
      setState(() => _error = e);
    }
  }

  @override
  Widget build(BuildContext context) {
    final channel = _channel;
    return Scaffold(
      backgroundColor: context.ytBackground,
      appBar: AppBar(
        backgroundColor: context.ytBackground,
        elevation: 0,
        title: Text(
          channel?.name ?? widget.name ?? 'Canal',
          style: const TextStyle(fontSize: 18, fontWeight: FontWeight.w700),
        ),
      ),
      body: _error != null
          ? YtEmptyState(
              icon: Icons.cloud_off_outlined,
              title: 'No se pudo cargar el canal',
              message: '$_error',
              actionLabel: 'Reintentar',
              onAction: _load,
            )
          : channel == null
          ? const Center(child: CircularProgressIndicator())
          : ListView(
              padding: const EdgeInsets.only(bottom: 32),
              children: [
                if (channel.banner != null)
                  AspectRatio(
                    aspectRatio: 6.2,
                    child: CachedNetworkImage(
                      imageUrl: channel.banner!,
                      fit: BoxFit.cover,
                      memCacheWidth: 1280,
                      errorWidget: (_, _, _) =>
                          ColoredBox(color: context.ytChip),
                    ),
                  ),
                Padding(
                  padding: const EdgeInsets.fromLTRB(16, 16, 16, 8),
                  child: Row(
                    children: [
                      ChannelAvatar(
                        url: channel.avatar,
                        name: channel.name ?? '',
                        size: 72,
                      ),
                      const SizedBox(width: 16),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              channel.name ?? widget.name ?? 'Canal',
                              style: const TextStyle(
                                fontSize: 22,
                                fontWeight: FontWeight.w700,
                              ),
                            ),
                            Text(
                              [
                                if (channel.handle != null) channel.handle!,
                                if (channel.subscriberCountText != null)
                                  channel.subscriberCountText!,
                              ].join(' • '),
                              style: TextStyle(
                                fontSize: 13,
                                color: context.ytSecondary,
                              ),
                            ),
                            const SizedBox(height: 10),
                            FilledButton(
                              onPressed: _toggleSubscribe,
                              style: FilledButton.styleFrom(
                                backgroundColor: (_subscribed ?? false)
                                    ? context.ytChip
                                    : context.ytText,
                                foregroundColor: (_subscribed ?? false)
                                    ? context.ytText
                                    : context.ytBackground,
                                shape: const StadiumBorder(),
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 16,
                                  vertical: 8,
                                ),
                                minimumSize: Size.zero,
                                tapTargetSize: MaterialTapTargetSize.shrinkWrap,
                              ),
                              child: Text(
                                (_subscribed ?? false)
                                    ? 'Suscrito'
                                    : 'Suscribirse',
                                style: const TextStyle(
                                  fontSize: 14,
                                  fontWeight: FontWeight.w600,
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: 8),
                for (final video in channel.page.videos)
                  VideoCard(
                    video: video,
                    onTap: () => openWatch(context, video),
                    onMenu: () => showVideoMenu(context, ref, video),
                  ),
                if (channel.page.shorts.isNotEmpty)
                  ShortsShelf(
                    shorts: channel.page.shorts,
                    onTap: (i) => openShorts(context, channel.page.shorts, i),
                  ),
              ],
            ),
    );
  }

  Future<void> _toggleSubscribe() async {
    final account = ref.read(accountProvider);
    if (account?.connected != true) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Inicia sesión para suscribirte')),
      );
      return;
    }
    final was = _subscribed ?? false;
    setState(() => _subscribed = !was);
    try {
      if (was) {
        await ref.read(innerTubeProvider).unsubscribe(widget.channelId);
      } else {
        await ref.read(innerTubeProvider).subscribe(widget.channelId);
      }
    } catch (_) {
      setState(() => _subscribed = was);
    }
  }
}
