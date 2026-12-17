import 'package:cached_network_image/cached_network_image.dart';
import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/app_providers.dart';
import '../core/innertube.dart';
import '../core/yt_theme.dart';
import '../widgets/nav.dart';
import '../widgets/yt_widgets.dart';

/// Página de canal súper iOS: nombre en título grande que colapsa
/// continuo con el scroll junto al volver de vidrio, banner en
/// tarjeta continua, avatar grande, handle/suscriptores
/// secundarios, botón Suscribirse pastilla que se convierte
/// (icono primero, base después) y sus videos en tarjetas iOS.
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
    final title = channel?.name ?? widget.name ?? 'Canal';
    return Scaffold(
      backgroundColor: context.ytBackground,
      body: SafeArea(
        bottom: false,
        child: CustomScrollView(
          slivers: [
            IosCollapsingHeaderSliver(title: title, showBack: true),
            if (_error != null)
              SliverFillRemaining(
                hasScrollBody: false,
                child: YtEmptyState(
                  icon: CupertinoIcons.cloud,
                  title: 'No se pudo cargar el canal',
                  message: '$_error',
                  actionLabel: 'Reintentar',
                  onAction: _load,
                ),
              )
            else if (channel == null)
              const SliverFillRemaining(
                hasScrollBody: false,
                child: Center(child: CircularProgressIndicator()),
              )
            else
              SliverList.list(
                children: [
                  if (channel.banner != null)
                    Padding(
                      padding: const EdgeInsets.fromLTRB(
                        IosDesign.pageMargin,
                        6,
                        IosDesign.pageMargin,
                        0,
                      ),
                      child: ClipRSuperellipse(
                        borderRadius: BorderRadius.circular(20),
                        child: AspectRatio(
                          aspectRatio: 6.2,
                          child: CachedNetworkImage(
                            imageUrl: channel.banner!,
                            fit: BoxFit.cover,
                            memCacheWidth: 1280,
                            errorWidget: (_, _, _) =>
                                ColoredBox(color: context.ytChip),
                          ),
                        ),
                      ),
                    ),
                  Padding(
                    padding: const EdgeInsets.fromLTRB(
                      IosDesign.titleMargin,
                      18,
                      IosDesign.titleMargin,
                      6,
                    ),
                    child: Row(
                      children: [
                        ChannelAvatar(
                          url: channel.avatar,
                          name: channel.name ?? '',
                          size: 80,
                        ),
                        const SizedBox(width: 16),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                title,
                                maxLines: 2,
                                overflow: TextOverflow.ellipsis,
                                style: const TextStyle(
                                  fontSize: 26,
                                  fontWeight: FontWeight.w800,
                                  letterSpacing: -0.6,
                                  height: 1.12,
                                ),
                              ),
                              const SizedBox(height: 4),
                              Text(
                                [
                                  if (channel.handle != null) channel.handle!,
                                  if (channel.subscriberCountText != null)
                                    channel.subscriberCountText!,
                                ].join(' • '),
                                style: TextStyle(
                                  fontSize: 14.5,
                                  color: context.ytSecondary,
                                ),
                              ),
                              const SizedBox(height: 14),
                              IosPillButton(
                                label: (_subscribed ?? false)
                                    ? 'Suscrito'
                                    : 'Suscribirse',
                                icon: (_subscribed ?? false)
                                    ? CupertinoIcons.checkmark_alt
                                    : CupertinoIcons.plus,
                                filled: !(_subscribed ?? false),
                                onTap: _toggleSubscribe,
                              ),
                            ],
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 10),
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
                  const SizedBox(height: 40),
                ],
              ),
          ],
        ),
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
      if (mounted) setState(() => _subscribed = was);
    }
  }
}
