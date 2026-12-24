# Arquitectura

## Principios

1. El núcleo (matemática, reglas, estadística, simulación, estrategias, datos, importación) es **Kotlin puro**
   y no depende de Android. La interfaz es una capa fina encima.
2. Exactitud antes que velocidad: análisis con racionales exactos, dinero en punto fijo, sin redondeos implícitos.
   Para simulación masiva hay caminos rápidos (`CompiledLayout`, `PocketSampler.nextPocketIndex`) que no crean
   objetos por tirada y se contrastan con el camino de referencia en las pruebas.
3. Una sola geometría: `BetCatalog` define todas las posiciones reglamentarias y sus coordenadas abstractas.
   Los dos estilos de paño solo cambian el dibujo.
4. Determinismo: semilla + versión del motor + configuración ⇒ mismo experimento.

## Módulos y dependencias

```
core-math ◄── core-roulette ◄──┬── core-simulation ──► core-statistics
                               ├── core-strategies
                               ├── core-data
                               └── core-import-export
android-app (Fase 2) ──► todos los core-*
```

| Módulo | Responsabilidad |
|---|---|
| core-math | `Rational`, `Money`, `CurrencySpec`, `ExactLinearSolver` |
| core-roulette | `Pocket`, `WheelKind`, `RouletteRules`, `BetType`, `BetSpot`, `BetCatalog`, `BetLayout`, `SpinResolver`, `ExactAnalyzer`, `PrisonChain`, `WheelProbabilities`, `CompiledLayout` |
| core-statistics | `RunningStats`, `Inference` (Wilson, χ², percentiles), `SpecialFunctions`, `DecimatedSeries`, `RunLengthHistogram` |
| core-simulation | `RandomSource`, `SplitMix64`, `Xoshiro256StarStar`, `PocketSampler`, `EngineVersion`, `SessionRunner` (sesión A+B+C sobre una fuente de tiradas fija o aleatoria; `LiveSession` paso a paso), `MassSimulation` (bloques combinables, semillas derivadas `Seeds.derive`, columnas por sesión), `SpinFrequencySimulation`, `SessionAnalysis` + `SessionTracker` (series ronda a ronda), `StatsReport`/`StatsReports` (indicadores Básico/Avanzado), `StrategyComparison`; paquete `research`: `SequenceAnalysis`, `WheelCategories`, `TimeMachine`, `StressTest`, `SensitivityAnalysis`, `FalseStrategyDetector`, `WheelProfile`, `SpinDataset` |
| core-strategies | `ChipDistribution`, `DistributionCatalog`, `ProgressionProgram`/`ProgressionEngine` (progresiones declarativas), `SessionRules`, `StopReason`, `StrategyDefinition`, `StrategyLibrary` (50 entradas), `StrategyCards` |
| core-data | `ExperimentRecord` (todo lo necesario para repetir un experimento), `StorageMode`, `ExperimentKind`, `StorageEstimator` |
| core-import-export | Secuencias, `SpinFileImporter` (TXT/CSV/JSON con fechas y ruedas), `SpinExport`, `CsvWriter` (Excel), `LayoutCodec`, `Json` (analizador estricto propio), `StrategyCodec`, `Experiments`/`ExperimentCodec`/`ExperimentRunner` (registro, repetición verificada y filas en flujo), `ReportCsv`, `BackupCodec` |

## Estrategias (implementado en Fase 3)

Cada estrategia = **A** distribución de fichas (`ChipDistribution`, en unidades base) + **B** progresión monetaria
(máquina de estados declarativa: incrementar, multiplicar, avanzar/retroceder en secuencia, reiniciar, cambiar de
distribución, condiciones sobre resultados previos, límites) + **C** reglas de sesión (capital, objetivo, límite
de pérdida, límites de mesa, duración). Las estrategias son datos validados, serializables a JSON; nunca código
ejecutable. La progresión recibe solo resultados ya liquidados: no tiene acceso a tiradas futuras.

Flujo de una ronda en `SessionRunner`: (1) comprobar fin manual, rondas, tiradas y ruina; (2) `ProgressionEngine.decide`
calcula el multiplicador exacto y el importe redondeado; (3) se aplican límites de mesa y de capital según las
políticas; (4) recién entonces se pide la tirada a la fuente; (5) si hay fichas en prisión se gira sin apuestas
nuevas hasta resolverlas; (6) el neto de la ronda actualiza el estado (`ProgressionEngine.update`); (7) objetivo y
límite de pérdida.

## Android (Fase 2 en adelante)

Kotlin, Jetpack Compose, Material 3, corrutinas (simulaciones en `Dispatchers.Default`, por bloques, con
cancelación cooperativa), Canvas para paños, ruleta y gráficos, SQLite del framework (`SQLiteOpenHelper`, D-059) y archivos privados para datos voluminosos; PDF con `PdfDocument`. `minSdk 26` (Android 8).
Sin permisos de red.

Restricción para el núcleo: no usar APIs del JDK ausentes en Android API 26 (por ejemplo `Math.multiplyHigh`,
`java.time` sin desugaring). Bytecode Java 17.

## Futura versión de Windows

- Los módulos `core-*` son librerías JVM: se consumen sin cambios desde **Compose Multiplatform for Desktop**
  (JVM), que es la opción recomendada a evaluar porque permite compartir también gran parte de la interfaz
  Compose.
- Para compartir la interfaz se extraerá un módulo `ui-shared` (Compose Multiplatform) con pantallas y Canvas;
  `android-app` y `desktop-app` quedarían como envoltorios de plataforma.
- Persistencia: evaluar Room KMP o SQLDelight para usar el mismo esquema en ambas plataformas; las interfaces
  de repositorio de `core-data` aíslan esa elección.
- Si en algún momento se necesitara un destino no JVM, los módulos `core-*` pueden migrarse a Kotlin
  Multiplatform; hoy solo usan `java.math.BigInteger/BigDecimal` y `java.security.SecureRandom`, sustituibles.
