# Documento de seguimiento — KB ROULETTE LAB

Última actualización: 2026-12-24 (Fase 7) · App 0.7.0 · Versión del motor: `1.0.0` · Generador: `xoshiro256**-1.0/splitmix64-seed/lemire-bounded/v1`

## Estado por fase

| Fase | Contenido | Estado |
|---|---|---|
| 1. Núcleo | Repositorio, arquitectura, motor de reglas, pruebas matemáticas | **Completada** |
| 2. Paños | App Android (Compose), paño clásico y minimalista, geometría táctil, análisis por número | **Completada** (falta prueba en dispositivo físico) |
| 3. Estrategias | Motor declarativo de progresiones, editor universal, biblioteca de 50 entradas | **Completada**: motor de progresiones, reglas de sesión, ejecutor de sesiones, 50 entradas con ficha, editor A+B+C, JSON de estrategias |
| 4. Simulación | Ruleta 2D, simulación masiva, sesiones con capital y límites | **Completada**: sesión paso a paso, ruleta 2D con estrategia en vivo, sesiones masivas por bloques (pausa, reanudación, cancelación, varios hilos con resultado idéntico), tiradas masivas con χ² y contraste exacto. Falta medir en dispositivo físico |
| 5. Estadísticas | Modos Básico y Avanzado, gráficos, comparador | **Completada**: informe único de indicadores con nivel Básico/Avanzado (sesión y sesiones masivas), gráficos (capital, apuestas, beneficio/pérdida por ronda, drawdown, rachas, histograma, distribución acumulada, máximas pérdidas, frecuencias por número y color, rachas de color, teórico frente a observado, comparación con intervalos), módulo Estadísticas, comparador de 2 a 16 estrategias con secuencia común, orden y filtro. Además: modo automático, velocidad, paño con apuesta y ganadoras resaltadas y estado de la progresión en la ruleta 2D (huecos de §12) y tiempo restante estimado (§13). Exportación de gráficos: completada en la Fase 7 |
| 6. Investigación | Frecuencias, rachas, datos históricos, sesgos | **Completada**: laboratorio con conjuntos históricos/simulados separados, frecuencias (número, color, paridad, mitades, docenas, columnas, sectores) con Wilson y χ², rachas (color, paridad, mitades, ganar/perder de la apuesta del editor) con Wald–Wolfowitz, retrasos, transiciones, autocorrelaciones con Ljung–Box, comparación de tramos, estudio de sesgos con exploración/validación, máquina del tiempo, pruebas de resistencia, perfiles de rueda, laboratorio de sensibilidad y detector de falsas estrategias |
| 7. Almacenamiento y exportaciones | SQLite, historial, CSV/JSON/PDF/PNG | **Completada**: base SQLite local con migración de los almacenes provisionales; historial con búsqueda, tipos, etiquetas, favoritos y notas; tres modalidades (resumen, muestreo, registro completo con tamaño estimado); repetición verificada por huella; exportación CSV (Excel), JSON, PDF, PNG de gráficos y del paño, comparativa e historial; importación TXT/CSV/JSON con fechas, identificador de rueda y registro de errores; favoritos en la biblioteca; copia de seguridad y restauración |
| 8. Validación | Pruebas funcionales, de interfaz y de rendimiento en dispositivos | Pendiente |
| 9. Distribución | APK de depuración, APK firmada, AAB, pipeline | Iniciada: CI compila APK de depuración (artefacto) y de distribución sin firmar |

## Pruebas obligatorias (sección 25)

| # | Prueba | Estado | Dónde |
|---|---|---|---|
| 1 | Rojo europeo 18/37 | ✅ | `ExactAnalyzerTest` |
| 2 | Rojo americano 18/38 | ✅ | `ExactAnalyzerTest` |
| 3 | VE europeo −1/37 por unidad (las 157 posiciones) | ✅ | `ExactAnalyzerTest` |
| 4 | VE americano −2/38 por unidad (161 posiciones; cinco números: −3/38) | ✅ | `ExactAnalyzerTest` |
| 5 | La Partage −1/74 en apuestas sencillas | ✅ | `ExactAnalyzerTest` |
| 6 | 35 plenos: P(beneficio) 35/37, +1 / −35 | ✅ | `ExactAnalyzerTest` |
| 7 | 36 plenos: empate en cubiertos, pérdida con cero | ✅ | `ExactAnalyzerTest` |
| 8 | Pagos convencionales y excepción 6:1 | ✅ | `ExactAnalyzerTest` |
| 9 | Apuestas superpuestas | ✅ | `ExactAnalyzerTest` |
| 10 | Posiciones geométricas válidas | ✅ | `GeometryTest`, `TableGeometryTest` |
| 11 | Estados de En Prison | ✅ | `EnPrisonTest` |
| 12 | Reglas de todas las progresiones | ✅ Secuencias controladas para cada familia (martingalas, aditivas, secuencias, Labouchère, Oscar's Grind, geométrica con redondeo, porcentual, recuperación, alternancia) | `SessionRunnerTest`, `StrategyLibraryTest` |
| 13 | Límites de mesa | ✅ Detener, apostar el máximo, reiniciar; mínimo por posición | `SessionRunnerTest.tableLimits` |
| 14 | Capital insuficiente | ✅ Ruina distinguida de capital insuficiente; importes fuera de rango sin desbordamiento | `SessionRunnerTest`, `SessionOverflowTest` |
| 15 | Reproducibilidad de semillas | ✅ Generador, semillas derivadas por sesión y resultados masivos independientes del tamaño de bloque y del número de hilos | `RandomTest`, `MassSimulationTest` |
| 16 | Consistencia Básico/Avanzado | ✅ Un único informe: el modo Básico es un subconjunto filtrado con valores idénticos; el selector no recalcula (probado también en la interfaz) | `StatisticsModesTest`, `Phase5Test` |
| 17 | Igualdad paño clásico/minimalista | ✅ Por construcción: `TableGeometry` y `TableViewport` no reciben el estilo; toda posición se alcanza tocando su ficha | `TableGeometryTest`, capturas `TableScreenshotTest` |
| 18 | Precisión monetaria | ✅ | `MoneyTest` |
| 19 | Integridad de importaciones/exportaciones | ✅ Secuencias TXT/CSV/JSON con fechas y ruedas, distribuciones, estrategias, experimentos y copias ida y vuelta exactas; CSV seguro para Excel; archivos malformados rechazados. La generación de PDF y PNG no tiene prueba automática todavía (se revisará en dispositivo en la Fase 8) | `SpinSequenceParserTest`, `LayoutCodecTest`, `StrategyCodecTest`, `Phase7Test`, `HistoryTest` |
| 20 | Recuperación de experimentos | ✅ Experimentos guardados se repiten con resultado idéntico (huella exacta) en sesiones masivas, sesión, tiradas y comparación; repetición cancelada devuelve nulo | `RandomTest`, `Phase7Test`, `HistoryTest` |
| 21 | Cancelación y pausa | ✅ Detención manual de una sesión; un bloque cancelado se descarta y al repetirlo el resultado es idéntico al de una ejecución sin interrupciones; pausa entre bloques; cancelación de tiradas masivas | `SessionRunnerTest`, `MassSimulationTest`, `SimulatorFlowTest` |

Resultados de la última ejecución: **164 pruebas, 0 fallos** (`./gradlew check` y pruebas de interfaz, JDK 21): 139 del
núcleo y 25 de interfaz Android (Robolectric: paño, biblioteca, ficha, editor de estrategias, ruleta 2D, sesiones
masivas, tiradas masivas, estadísticas, comparador en teléfono y tableta, laboratorio, guardado con muestreo y
repetición verificada desde el historial, importación con fechas y ruedas, búsqueda y filtros del historial,
migración de datos anteriores, copia de configuración, diálogo de guardado, capturas).

Valores exactos adicionales verificados:
- En Prison "permanece retenida": −1/74. "Pierde con segundo cero": −19/1369. Por niveles con máximo 2: −685/49987.
- Rojo + negro simultáneos en prisión: resultados correlacionados resueltos exactamente.
- Las 15 distribuciones estudiadas con importes de "retorno bruto uniforme" son equivalentes a n plenos.
- Contraste simulación-análisis dentro de ±5 errores estándar (35 plenos, 10⁶ tiradas; En Prison, 4·10⁵ rondas).
- Camino rápido de sesiones idéntico al liquidador general en las 50 entradas (Europea y La Partage).
- Sesión paso a paso idéntica a la ejecución completa (Labouchère con En Prison).
- Apuesta plana en 400 sesiones × 500 tiradas: retorno observado por unidad apostada dentro de ±5 EE de −1/37.
- Rueda experimental con el 17 de peso doble: frecuencia observada coherente con el modelo.
- Identidad beneficio bruto − pérdida bruta = neto en las 50 entradas (Europea y En Prison), sesión a sesión.
- Sesión detallada (`SessionAnalysis`) idéntica a la ejecución simple; comparación controlada: cada estrategia ve la
  misma secuencia de casillas en cada sesión.

## Rendimiento medido

| Entorno | Prueba | Resultado |
|---|---|---|
| JVM 21, Xeon 2,3 GHz, 1 hilo (contenedor de desarrollo) | 10⁸ tiradas con `CompiledLayout` + `PocketSampler` | 0,42 s (≈ 237 M tiradas/s) |
| Ídem | Tiradas masivas con estadísticas (`SpinFrequencySimulation`, rojo, 2·10⁷) | ≈ 80 M tiradas/s |
| Ídem | Sesiones de martingala clásica (2000 × hasta 1000 tiradas, ≈ 1,17·10⁶ tiradas, incluye arranque de la JVM) | ≈ 2,8–3,1 M tiradas/s (antes de optimizar `Rational`: 0,3 M) |
| Robolectric (no representativo) | 1000 sesiones de martingala desde la interfaz | ≈ 0,6 M tiradas/s |

Esto **no** representa el rendimiento en Android. La app muestra las tiradas por segundo medidas en cada ejecución;
los benchmarks en dispositivos reales se harán en la Fase 8 y no se promete ninguna cifra para teléfonos hasta medirla.
Con las cifras de la JVM, 10⁷ tiradas de sesiones con progresión tardarían unos segundos y 10⁸ (modo investigación)
unos minutos en un núcleo; en un teléfono cabe esperar bastante menos, pendiente de medir.

## Tamaños de la aplicación

| Variante | Tamaño |
|---|---|
| APK de depuración | 12,8 MB |
| APK de distribución (R8, sin firmar) | 1,9 MB |

## Pendientes y limitaciones conocidas

- La app no se ha probado todavía en un dispositivo o emulador real: las pruebas de interfaz se ejecutan con
  Robolectric. La APK de distribución minimizada (R8) compila, pero no se ejecutó.
- Los nombres de apuestas y distribuciones provienen del núcleo en español; la traducción al inglés/portugués
  requerirá claves de traducción para esos textos (la interfaz ya usa `strings.xml`).
- La sesión de la ruleta 2D en vivo no se guarda en el historial (sí la sesión detallada de Estadísticas, con la misma
  estrategia y semilla).
- Un campo de texto dentro de un diálogo no llega a reposo en Robolectric con gráficos nativos (también con un
  AlertDialog mínimo); la prueba avanza el reloj manualmente. Falta confirmarlo en un dispositivo real (Fase 8).
- La restauración de copias lee el archivo completo en memoria (máx. 120 MB).
- Los histogramas y percentiles de sesiones masivas guardan una columna por sesión (≈ 30 bytes/sesión: unos 30 MB
  con 10⁶ sesiones). Las series de una sesión se reducen a 1024 tramos mínimo–máximo solo para dibujar.
- Las etiquetas de indicadores proceden del núcleo en español (igual que los nombres de apuestas).
- La ruleta 2D es una representación del orden físico; no modela física de la bola (el resultado lo decide el generador).

- Bibliografía: las reglas de los sistemas se contrastaron solo con resúmenes de búsqueda de sitios mayormente comerciales;
  los libros de referencia no se consultaron (ver `BIBLIOGRAFIA.md`). Los pagos,
  el orden de los cilindros y la composición de los sectores son conocimiento estándar y están verificados
  por pruebas de consistencia internas, pero falta contrastarlos con reglamentos oficiales.
- La cadena de Markov de En Prison está limitada a 600 estados; configuraciones mayores deberán usar simulación
  (se informa con un error explícito, no con un valor aproximado silencioso).
- Las posiciones americanas 0-2, 00-2 y el trío 0-00-2 dependen del casino: falta una opción para desactivarlas.
- Las reglas La Partage/En Prison se aplican a 0 y 00 por igual si se configuran sobre doble cero.

### Pendiente para la Fase 8
- Medir rendimiento y probar en dispositivo real (incluidos PDF, PNG y selector de documentos).
- Sustituir `TabRow`/`ScrollableTabRow` obsoletos por las variantes Primary.
