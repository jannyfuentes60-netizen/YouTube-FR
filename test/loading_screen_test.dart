import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:pocoyitube/core/yt_theme.dart';
import 'package:pocoyitube/widgets/pocoyi_loading.dart';
import 'package:shared_preferences/shared_preferences.dart';

void main() {
  testWidgets('mensajes rotan cada 1.8 s y el último se queda', (
    tester,
  ) async {
    SharedPreferences.setMockInitialValues({});
    await tester.pumpWidget(
      ProviderScope(
        child: MaterialApp(
          theme: ytTheme(Brightness.dark),
          home: const Scaffold(body: PocoyiLoadingScreen()),
        ),
      ),
    );
    expect(find.text('Obteniendo la mejor calidad para ti…'), findsOneWidget);
    await tester.pump(const Duration(milliseconds: 1800));
    await tester.pump(const Duration(milliseconds: 400));
    expect(find.text('Preparando tu Inicio…'), findsOneWidget);
    // Hasta el último y más allá: no vuelve al primero.
    await tester.pump(const Duration(seconds: 10));
    await tester.pump(const Duration(milliseconds: 400));
    expect(find.text('Casi listo…'), findsOneWidget);
    expect(find.text('Obteniendo la mejor calidad para ti…'), findsNothing);
  });
}
