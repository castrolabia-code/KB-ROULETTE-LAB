# Documento de seguimiento — KB ROULETTE LAB

Última actualización: 2026-12-20 (Fase 2) · App 0.2.0 · Versión del motor: `1.0.0` · Generador: `xoshiro256**-1.0/splitmix64-seed/lemire-bounded/v1`

## Estado por fase

| Fase | Contenido | Estado |
|---|---|---|
| 1. Núcleo | Repositorio, arquitectura, motor de reglas, pruebas matemáticas | **Completada** |
| 2. Paños | App Android (Compose), paño clásico y minimalista, geometría táctil, análisis por número | **Completada** (falta prueba en dispositivo físico) |
| 3. Estrategias | Motor declarativo de progresiones, editor universal, biblioteca de 50 entradas | Siguiente. Ya hay distribuciones (15) y sectores (4 + vecinos), visibles en la Biblioteca |
| 4. Simulación | Ruleta 2D, simulación masiva, sesiones con capital y límites | Iniciada: generador, muestreo, camino rápido precompilado |
| 5. Estadísticas | Modos Básico y Avanzado, gráficos, comparador | Iniciada: Welford, Wilson, χ², percentiles |
| 6. Investigación | Frecuencias, rachas, datos históricos, sesgos | Pendiente |
| 7. Almacenamiento y exportaciones | Room, historial, CSV/JSON/PDF/PNG | Iniciada: importación de secuencias, formato `LayoutCodec` y guardado local provisional de distribuciones |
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
| 12 | Reglas de todas las progresiones | ⏳ Fase 3 | — |
| 13 | Límites de mesa | ⏳ Fase 4 | — |
| 14 | Capital insuficiente | ⏳ Fase 4 | — |
| 15 | Reproducibilidad de semillas | ✅ | `RandomTest` |
| 16 | Consistencia Básico/Avanzado | ⏳ Fase 5 | — |
| 17 | Igualdad paño clásico/minimalista | ✅ Por construcción: `TableGeometry` y `TableViewport` no reciben el estilo; toda posición se alcanza tocando su ficha | `TableGeometryTest`, capturas `TableScreenshotTest` |
| 18 | Precisión monetaria | ✅ | `MoneyTest` |
| 19 | Integridad de importaciones/exportaciones | 🟡 Parcial (secuencias de texto, distribuciones) | `SpinSequenceParserTest`, `LayoutCodecTest` |
| 20 | Recuperación de experimentos | ⏳ Fase 7 (instantánea del generador ya probada) | `RandomTest` |
| 21 | Cancelación y pausa | ⏳ Fase 4 | — |

Resultados de la última ejecución: **85 pruebas, 0 fallos** (`./gradlew check`, JDK 21): 78 del núcleo y 7 de
interfaz Android (Robolectric: flujo real de la actividad —tocar el paño, deshacer, cargar desde la biblioteca— y
capturas de ambos paños en horizontal, vertical, claro y oscuro).

Valores exactos adicionales verificados:
- En Prison "permanece retenida": −1/74. "Pierde con segundo cero": −19/1369. Por niveles con máximo 2: −685/49987.
- Rojo + negro simultáneos en prisión: resultados correlacionados resueltos exactamente.
- Las 15 distribuciones estudiadas con importes de "retorno bruto uniforme" son equivalentes a n plenos.
- Contraste simulación-análisis dentro de ±5 errores estándar (35 plenos, 10⁶ tiradas; En Prison, 4·10⁵ rondas).

## Rendimiento medido

| Entorno | Prueba | Resultado |
|---|---|---|
| JVM 21, Xeon 2,3 GHz, 1 hilo (contenedor de desarrollo) | 10⁸ tiradas con `CompiledLayout` + `PocketSampler` | 0,42 s (≈ 237 M tiradas/s) |

Esto **no** representa el rendimiento en Android. Los benchmarks en dispositivos reales se harán en las
Fases 4 y 8; no se promete ninguna cifra para teléfonos hasta medirla.

## Tamaños de la aplicación

| Variante | Tamaño |
|---|---|
| APK de depuración | 11,5 MB |
| APK de distribución (R8, sin firmar) | 1,4 MB |

## Pendientes y limitaciones conocidas

- La app no se ha probado todavía en un dispositivo o emulador real: las pruebas de interfaz se ejecutan con
  Robolectric. La APK de distribución minimizada (R8) compila, pero no se ejecutó.
- Los nombres de apuestas y distribuciones provienen del núcleo en español; la traducción al inglés/portugués
  requerirá claves de traducción para esos textos (la interfaz ya usa `strings.xml`).
- Guardado de distribuciones en SharedPreferences: provisional hasta Room (Fase 7).
- El botón "Simular" del editor está deshabilitado hasta la Fase 4.

- Bibliografía: ninguna fuente fue consultada todavía en esta fase (ver `BIBLIOGRAFIA.md`). Los pagos,
  el orden de los cilindros y la composición de los sectores son conocimiento estándar y están verificados
  por pruebas de consistencia internas, pero falta contrastarlos con reglamentos oficiales.
- La cadena de Markov de En Prison está limitada a 600 estados; configuraciones mayores deberán usar simulación
  (se informa con un error explícito, no con un valor aproximado silencioso).
- Las posiciones americanas 0-2, 00-2 y el trío 0-00-2 dependen del casino: falta una opción para desactivarlas.
- Las reglas La Partage/En Prison se aplican a 0 y 00 por igual si se configuran sobre doble cero.
