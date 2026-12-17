import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:pocoyitube/core/host.dart';
import 'package:pocoyitube/core/innertube.dart';

Map<String, dynamic> fixture(String name) {
  final raw = File('test/fixtures/$name').readAsStringSync();
  return jsonDecode(raw) as Map<String, dynamic>;
}

void main() {
  test('parsea búsqueda real: videos, shorts, chips, continuación', () {
    final page = parsePage(fixture('search.json'));
    expect(page.videos, isNotEmpty);
    final first = page.videos.first;
    expect(first.id, isNotEmpty);
    expect(first.title, isNotEmpty);
    expect(first.thumbnail, contains('ytimg'));
    expect(page.shorts, isNotEmpty);
    expect(page.shorts.first.isShort, isTrue);
    expect(page.continuation, isNotNull);
    expect(page.continuation!.length, greaterThan(20));
  });

  test('parsea página de video real: título, canal, relacionados', () {
    final info = parseWatch(fixture('next.json'));
    expect(info.title, contains('Never Gonna Give You Up'));
    expect(info.channelName, 'Rick Astley');
    expect(info.channelId, isNotEmpty);
    expect(info.related, isNotEmpty);
    expect(info.related.first.thumbnail, contains('ytimg'));
    expect(info.commentsContinuation, 'COMMENTS_TOKEN');
  });

  test('sugerencias del buscador oficial', () {
    const raw =
        'window.google.ac.h(["payaso",[["payaso de rodeo",0,[512,433]],["payaso",0,[512,433]]]])';
    expect(parseSuggestions(raw), ['payaso de rodeo', 'payaso']);
  });

  test('videoId desde enlaces compartidos', () {
    expect(
      videoIdFromText('https://youtu.be/xnOlUcHwyyg?si=abc'),
      'xnOlUcHwyyg',
    );
    expect(
      videoIdFromText('https://www.youtube.com/shorts/gKVWRwpT-uM'),
      'gKVWRwpT-uM',
    );
    expect(videoIdFromText('hola'), isNull);
  });
}
