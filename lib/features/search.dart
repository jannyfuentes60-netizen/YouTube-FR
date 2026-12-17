import 'dart:async';

import 'package:flutter/cupertino.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/app_providers.dart';
import '../core/models.dart';
import '../core/settings.dart';
import '../core/yt_theme.dart';
import '../widgets/mornye_chrome.dart';
import '../widgets/nav.dart';
import '../widgets/pocoyi_pressable.dart';
import '../widgets/yt_widgets.dart';

/// Filtros oficiales de búsqueda (params InnerTube conocidos).
const searchFilters = <String, String?>{
  'Todo': null,
  'Shorts': 'EgQQARgB',
  'Videos': 'EgQQARgC',
  'En vivo': 'EgQQARgD',
  'Canales': 'EgQQARgE',
};

/// Buscar súper iOS: título grande que colapsa continuo con el
/// scroll, buscador flotante de vidrio Mornye real siempre pegado
/// bajo el título (como iOS 26), filtros en barra de vidrio y
/// sugerencias/historial en filas iOS con press de resorte.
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
    _controller.addListener(_onTextChanged);
    if (widget.initialQuery != null && widget.initialQuery!.isNotEmpty) {
      _controller.text = widget.initialQuery!;
      _submit(widget.initialQuery!);
    } else {
      WidgetsBinding.instance.addPostFrameCallback(
        (_) => _focus.requestFocus(),
      );
    }
  }

  void _onTextChanged() {
    // El botón de limpiar aparece/desaparece con el texto.
    if (mounted) setState(() {});
  }

  @override
  void dispose() {
    _debounce?.cancel();
    _controller.removeListener(_onTextChanged);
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
        bottom: false,
        child: CustomScrollView(
          keyboardDismissBehavior: ScrollViewKeyboardDismissBehavior.onDrag,
          slivers: [
            IosCollapsingHeaderSliver(
              title: 'Buscar',
              showBack: true,
              bottomHeight: 60,
              bottom: _searchField(context),
            ),
            if (_submittedQuery != null)
              SliverToBoxAdapter(
                child: GlassChipsRow(
                  chips: searchFilters.keys.toList(),
                  selected: _filter,
                  onSelected: (filter) {
                    setState(() => _filter = filter);
                    _submit(_submittedQuery!);
                  },
                ),
              ),
            if (showSuggestions && _results == null)
              _suggestionsSliver(history)
            else
              _resultsSliver(),
            const SliverToBoxAdapter(child: SizedBox(height: 40)),
          ],
        ),
      ),
    );
  }

  /// Buscador en cápsula de vidrio Mornye real: lupa, texto 17 y
  /// botón de limpiar iOS que aparece con el texto.
  Widget _searchField(BuildContext context) {
    return MornyeGlass.navigation(
      blurEnabled: true,
      radius: 26,
      child: TextField(
        controller: _controller,
        focusNode: _focus,
        textInputAction: TextInputAction.search,
        onChanged: _onChanged,
        onSubmitted: _submit,
        style: TextStyle(
          fontSize: 17,
          letterSpacing: -0.2,
          color: context.ytText,
        ),
        decoration: InputDecoration(
          hintText: 'Buscar en PocoyiTUBE',
          hintStyle: TextStyle(
            fontSize: 17,
            letterSpacing: -0.2,
            color: context.ytSecondary,
          ),
          border: InputBorder.none,
          prefixIcon: Icon(
            CupertinoIcons.search,
            size: 21,
            color: context.ytSecondary,
          ),
          prefixIconConstraints: const BoxConstraints.tightFor(
            width: 46,
            height: 52,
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
                    CupertinoIcons.clear_circled_solid,
                    size: 20,
                    color: context.ytSecondary,
                  ),
                ),
          contentPadding: const EdgeInsets.symmetric(vertical: 15),
        ),
      ),
    );
  }

  Widget _suggestionsSliver(List<String> history) {
    final query = _controller.text.trim();
    final items = query.isEmpty ? history : _suggestions;
    if (items.isEmpty) {
      return const SliverToBoxAdapter(child: SizedBox.shrink());
    }
    return SliverList.builder(
      itemCount: items.length + (query.isEmpty && history.isNotEmpty ? 2 : 0),
      itemBuilder: (context, index) {
        if (query.isEmpty && index == 0) {
          return const IosSectionHeader(title: 'Recientes', topPadding: 14);
        }
        final itemIndex = query.isEmpty ? index - 1 : index;
        if (query.isEmpty && itemIndex == items.length) {
          return PocoyiPressable(
            onTap: () =>
                ref.read(settingsProvider.notifier).clearSearchHistory(),
            pressedScale: 0.99,
            child: Padding(
              padding: const EdgeInsets.fromLTRB(
                IosDesign.titleMargin,
                14,
                IosDesign.titleMargin,
                14,
              ),
              child: const Text(
                'Borrar historial de búsqueda',
                style: TextStyle(
                  fontSize: 16,
                  fontWeight: FontWeight.w500,
                  color: YtColors.systemRed,
                ),
              ),
            ),
          );
        }
        final item = items[itemIndex];
        return Column(
          children: [
            PocoyiPressable(
              onTap: () {
                _controller.text = item;
                _submit(item);
              },
              pressedScale: 0.99,
              child: Padding(
                padding: const EdgeInsets.fromLTRB(
                  IosDesign.titleMargin,
                  13,
                  8,
                  13,
                ),
                child: Row(
                  children: [
                    Icon(
                      query.isEmpty
                          ? CupertinoIcons.clock
                          : CupertinoIcons.search,
                      size: 21,
                      color: context.ytSecondary,
                    ),
                    const SizedBox(width: 14),
                    Expanded(
                      child: Text(
                        item,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                          fontSize: 17,
                          letterSpacing: -0.2,
                        ),
                      ),
                    ),
                    IconButton(
                      icon: Icon(
                        CupertinoIcons.arrow_up_left,
                        color: context.ytSecondary,
                        size: 18,
                      ),
                      onPressed: () {
                        _controller.text = item;
                        _controller.selection = TextSelection.collapsed(
                          offset: item.length,
                        );
                        _onChanged(item);
                      },
                    ),
                  ],
                ),
              ),
            ),
            if (itemIndex < items.length - 1)
              Divider(
                height: 0.5,
                indent: 55,
                endIndent: IosDesign.titleMargin,
                color: context.ytSeparator,
              ),
          ],
        );
      },
    );
  }

  Widget _resultsSliver() {
    if (_loading) {
      return const SliverFillRemaining(
        hasScrollBody: false,
        child: Center(child: CircularProgressIndicator()),
      );
    }
    if (_error != null) {
      return SliverFillRemaining(
        hasScrollBody: false,
        child: YtEmptyState(
          icon: CupertinoIcons.cloud,
          title: 'No se pudo buscar',
          message: '$_error',
          actionLabel: 'Reintentar',
          onAction: () => _submit(_submittedQuery ?? ''),
        ),
      );
    }
    final page = _results;
    if (page == null) {
      return const SliverToBoxAdapter(child: SizedBox.shrink());
    }
    if (page.isEmpty && page.channels.isEmpty) {
      return const SliverFillRemaining(
        hasScrollBody: false,
        child: YtEmptyState(
          icon: CupertinoIcons.search,
          title: 'Sin resultados',
          message: 'Prueba con otras palabras o quita los filtros.',
        ),
      );
    }
    return SliverList.list(
      children: [
        if (page.channels.isNotEmpty)
          Padding(
            padding: const EdgeInsets.only(bottom: 8),
            child: IosGroup(
              title: 'Canales',
              titleTopPadding: 10,
              dividerIndent: 80,
              children: [
                for (final channel in page.channels)
                  IosRow(
                    leading: ChannelAvatar(
                      url: channel.avatar,
                      name: channel.name,
                      size: 52,
                    ),
                    title: channel.name,
                    titleStyle: const TextStyle(
                      fontSize: 17,
                      fontWeight: FontWeight.w600,
                      letterSpacing: -0.2,
                    ),
                    subtitle: 'Canal',
                    onTap: () =>
                        openChannel(context, channel.id, name: channel.name),
                  ),
              ],
            ),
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
