import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/app_providers.dart';
import '../core/models.dart';
import '../core/settings.dart';
import '../core/yt_theme.dart';
import '../widgets/mornye_chrome.dart';
import '../widgets/nav.dart';
import '../widgets/yt_widgets.dart';

/// Filtros oficiales de búsqueda (params InnerTube conocidos).
const searchFilters = <String, String?>{
  'Todo': null,
  'Shorts': 'EgQQARgB',
  'Videos': 'EgQQARgC',
  'En vivo': 'EgQQARgD',
  'Canales': 'EgQQARgE',
};

class SearchPage extends ConsumerStatefulWidget {
  const SearchPage({super.key, this.initialQuery});
  final String? initialQuery;

  @override
  ConsumerState<SearchPage> createState() => _SearchPageState();
}

class _SearchPageState extends ConsumerState<SearchPage> {
  final _controller = TextEditingController();
  final _focus = FocusNode();
  Timer? _debounce;
  List<String> _suggestions = const [];
  YtPage? _results;
  String? _submittedQuery;
  String _filter = 'Todo';
  bool _loading = false;
  Object? _error;

  @override
  void initState() {
    super.initState();
    if (widget.initialQuery != null && widget.initialQuery!.isNotEmpty) {
      _controller.text = widget.initialQuery!;
      _submit(widget.initialQuery!);
    } else {
      WidgetsBinding.instance.addPostFrameCallback(
        (_) => _focus.requestFocus(),
      );
    }
  }

  @override
  void dispose() {
    _debounce?.cancel();
    _controller.dispose();
    _focus.dispose();
    super.dispose();
  }

  void _onChanged(String value) {
    _debounce?.cancel();
    if (value.trim().isEmpty) {
      setState(() => _suggestions = const []);
      return;
    }
    _debounce = Timer(const Duration(milliseconds: 180), () async {
      try {
        final suggestions = await ref
            .read(innerTubeProvider)
            .suggestions(value);
        if (!mounted || _controller.text != value) return;
        setState(() => _suggestions = suggestions);
      } catch (_) {}
    });
  }

  Future<void> _submit(String query) async {
    final trimmed = query.trim();
    if (trimmed.isEmpty) return;
    _focus.unfocus();
    ref.read(settingsProvider.notifier).addSearchHistory(trimmed);
    setState(() {
      _submittedQuery = trimmed;
      _loading = true;
      _error = null;
      _suggestions = const [];
    });
    try {
      final account = ref.read(accountProvider);
      final page = await ref
          .read(innerTubeProvider)
          .search(
            trimmed,
            params: searchFilters[_filter],
            auth: account?.connected == true,
          );
      if (!mounted) return;
      setState(() {
        _results = page;
        _loading = false;
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _error = e;
        _loading = false;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final history = ref.watch(settingsProvider).searchHistory;
    final showSuggestions =
        _submittedQuery == null || _focus.hasFocus && _suggestions.isNotEmpty;
    return Scaffold(
      backgroundColor: context.ytBackground,
      body: SafeArea(
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(4, 8, 12, 8),
              child: Row(
                children: [
                  IconButton(
                    onPressed: () => Navigator.of(context).pop(),
                    icon: Icon(Icons.arrow_back, color: context.ytText),
                  ),
                  Expanded(
                    child: MornyeGlass.navigation(
                      blurEnabled: true,
                      radius: 24,
                      child: TextField(
                        controller: _controller,
                        focusNode: _focus,
                        textInputAction: TextInputAction.search,
                        onChanged: _onChanged,
                        onSubmitted: _submit,
                        style: TextStyle(fontSize: 16, color: context.ytText),
                        decoration: InputDecoration(
                          hintText: 'Buscar en PocoyiTUBE',
                          hintStyle: TextStyle(color: context.ytSecondary),
                          border: InputBorder.none,
                          contentPadding: const EdgeInsets.symmetric(
                            horizontal: 16,
                            vertical: 12,
                          ),
                          suffixIcon: _controller.text.isEmpty
                              ? null
                              : IconButton(
                                  onPressed: () {
                                    _controller.clear();
                                    setState(() {
                                      _suggestions = const [];
                                      _submittedQuery = null;
                                      _results = null;
                                    });
                                    _focus.requestFocus();
                                  },
                                  icon: Icon(
                                    Icons.close,
                                    color: context.ytText,
                                  ),
                                ),
                        ),
                      ),
                    ),
                  ),
                ],
              ),
            ),
            if (_submittedQuery != null)
              GlassChipsRow(
                chips: searchFilters.keys.toList(),
                selected: _filter,
                onSelected: (filter) {
                  setState(() => _filter = filter);
                  _submit(_submittedQuery!);
                },
              ),
            Expanded(
              child: showSuggestions && _results == null
                  ? _suggestionsList(history)
                  : _resultsList(),
            ),
          ],
        ),
      ),
    );
  }

  Widget _suggestionsList(List<String> history) {
    final query = _controller.text.trim();
    final items = query.isEmpty ? history : _suggestions;
    if (items.isEmpty) {
      return const SizedBox.shrink();
    }
    return ListView.builder(
      itemCount: items.length + (query.isEmpty && history.isNotEmpty ? 1 : 0),
      itemBuilder: (context, index) {
        if (query.isEmpty && history.isNotEmpty && index == items.length) {
          return ListTile(
            title: Text(
              'Borrar historial de búsqueda',
              style: TextStyle(color: context.ytSecondary),
            ),
            onTap: () =>
                ref.read(settingsProvider.notifier).clearSearchHistory(),
          );
        }
        final item = items[index];
        return ListTile(
          leading: Icon(
            query.isEmpty ? Icons.history : Icons.search,
            color: context.ytText,
          ),
          title: Text(
            item,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w500),
          ),
          trailing: IconButton(
            icon: Icon(Icons.north_west, color: context.ytSecondary, size: 18),
            onPressed: () {
              _controller.text = item;
              _controller.selection = TextSelection.collapsed(
                offset: item.length,
              );
              _onChanged(item);
            },
          ),
          onTap: () {
            _controller.text = item;
            _submit(item);
          },
        );
      },
    );
  }

  Widget _resultsList() {
    if (_loading) {
      return const Center(child: CircularProgressIndicator());
    }
    if (_error != null) {
      return YtEmptyState(
        icon: Icons.cloud_off_outlined,
        title: 'No se pudo buscar',
        message: '$_error',
        actionLabel: 'Reintentar',
        onAction: () => _submit(_submittedQuery ?? ''),
      );
    }
    final page = _results;
    if (page == null) return const SizedBox.shrink();
    if (page.isEmpty && page.channels.isEmpty) {
      return YtEmptyState(
        icon: Icons.search_off_outlined,
        title: 'Sin resultados',
        message: 'Prueba con otras palabras o quita los filtros.',
      );
    }
    return ListView(
      padding: const EdgeInsets.only(bottom: 32),
      children: [
        for (final channel in page.channels)
          ListTile(
            leading: ChannelAvatar(
              url: channel.avatar,
              name: channel.name,
              size: 48,
            ),
            title: Text(
              channel.name,
              style: const TextStyle(fontWeight: FontWeight.w600),
            ),
            subtitle: const Text('Canal'),
            onTap: () => openChannel(context, channel.id, name: channel.name),
          ),
        if (page.shorts.isNotEmpty && _filter != 'Videos')
          ShortsShelf(
            shorts: page.shorts,
            onTap: (i) => openShorts(context, page.shorts, i),
          ),
        for (final video in page.videos)
          VideoCard(
            video: video,
            onTap: () => openWatch(context, video),
            onMenu: () => showVideoMenu(context, ref, video),
            onChannelTap: video.channelId == null
                ? null
                : () => openChannel(
                    context,
                    video.channelId!,
                    name: video.channelName,
                  ),
          ),
      ],
    );
  }
}
