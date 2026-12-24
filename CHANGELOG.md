# Registro de cambios

## [0.7.0] — Fase 7: almacenamiento y exportaciones — 2026-12-24

### Añadido
- `core-data`: `ExperimentRecord` con estrategias, reglas, semilla, versión del motor y del generador, parámetros,
  modelo de rueda, indicadores, etiquetas, favorito, notas y huella; `StorageEstimator` para las tres modalidades.
- `core-import-export`: `SpinFileImporter` (TXT/CSV/JSON con fechas, identificadores de rueda, registro de errores y
  detección de formato), `SpinExport` (`kbrl-spins` v1), `CsvWriter` (Excel en español, protección contra fórmulas),
  `Experiments`/`ExperimentCodec` (`kbrl-experiment` v1), `ExperimentRunner` (repetición verificada y filas por bloques
  con cancelación), `ReportCsv`, `BackupCodec` (`kbrl-backup` v1).
- App 0.7.0: base SQLite local con migración de los almacenes anteriores; módulo Historial (búsqueda, tipos,
  etiquetas, favoritos, notas, repetir y verificar, exportaciones); guardar y exportar desde sesiones masivas, tiradas
  masivas, sesión detallada y comparador (CSV, PDF, JSON, PNG); imagen PNG del paño; importación de tiradas con
  fechas y ruedas y registro visible; exportación de conjuntos; favoritos en la biblioteca; copia de seguridad,
  restauración, espacio usado y borrado del historial en Configuración.


## [0.6.0] — Fase 6: investigación — 2026-12-24

### Añadido
- `core-simulation/research`: `SequenceAnalysis` (frecuencias absolutas/relativas/esperadas por número y agrupaciones
  con Wilson y χ², retrasos, rachas con Wald–Wolfowitz y probabilidad de la racha máxima, transiciones con χ² de
  independencia, autocorrelaciones con Ljung–Box, comparación de tramos, estudio de sesgos con exploración/validación,
  corrección de Bonferroni y muestra necesaria), `TimeMachine`, `StressTest` (5 escenarios × capitales × máximos de
  mesa), `SensitivityAnalysis` (6 parámetros), `FalseStrategyDetector`, `WheelProfile`, `SpinDataset`, `DataOrigin`.
- App 0.6.0: módulo Laboratorio de investigación (datos, frecuencias, rachas y retrasos, independencia, sesgos,
  máquina del tiempo, resistencia, sensibilidad), importación de tiradas desde texto o archivo con registro de errores,
  generación de datos simulados, perfiles de rueda; detector de falsas estrategias en sesiones masivas y comparador.

### Corregido
- Con una rueda experimental, el valor esperado exacto de los informes ignoraba el modelo y usaba la rueda equilibrada.

## [0.5.0] — Fase 5: estadísticas — 2026-12-23

### Añadido
- `core-statistics`: `DecimatedSeries` (reducción de series con envolvente mínimo–máximo) y `RunLengthHistogram`.
- `core-simulation`: `StatsReport` con indicadores de nivel Básico/Avanzado para sesiones masivas y para una sesión
  (beneficio y pérdida brutos, VE exacto, varianza, desviación, retornos, capitales extremos, apuestas máxima y media,
  drawdown máximo y medio, mediana y percentiles, frecuencias de agotamiento/límite/objetivo con Wilson,
  supervivencia, factor de beneficio, IC y error de estimación, teórico frente a observado, capital requerido
  observado) y notas sobre sus limitaciones; `SessionAnalysis`/`SessionTracker` (series ronda a ronda);
  `StrategyComparison` (2 a 16 estrategias, comparación controlada); rachas de color en tiradas masivas.
- App 0.5.0: selector Básico/Avanzado (en cada vista y en Configuración); módulo Estadísticas (sesión detallada,
  sesiones masivas con filtro por motivo de fin, tiradas); gráficos con selección de valores y zoom; comparador con
  orden y filtro por indicador y gráfico comparativo con intervalos.
- Ruleta 2D: Automático/Pausar/Continuar/Finalizar, velocidad configurable, paño con la apuesta jugada y el número y
  las apuestas ganadoras resaltados, estado de la progresión y estadísticas en vivo de la sesión.
- Tiempo restante estimado en sesiones masivas, tiradas masivas y comparador.

### Cambiado
- `SessionResult` incluye beneficio bruto, pérdida bruta y apostado por distribución.

## [0.4.0] — Fase 4: simulación — 2026-12-23

### Añadido
- `core-simulation`: sesión paso a paso (`SessionRunner.start`: apuesta decidida antes de cada tirada, tiradas de
  prisión, detención entre rondas); simulación masiva de sesiones por bloques (`MassSimulation`) con semillas
  derivadas por sesión, pausa, reanudación, cancelación y combinación determinista entre hilos; resumen con motivos
  de fin, intervalos de Wilson, IC de la media, percentiles, histograma, caída máxima, racha perdedora y retorno
  observado por unidad apostada frente al exacto; tiradas masivas de una distribución (`SpinFrequencySimulation`)
  con frecuencias por casilla, χ² y contraste con el valor esperado exacto.
- App 0.4.0: módulo Simulador con tres pestañas: ruleta 2D (orden físico, animación opcional, giro aleatorio o
  número manual, historial, estrategia en vivo con la apuesta visible antes de girar), sesiones masivas (desde la
  ficha de cualquier estrategia) y tiradas masivas del paño del editor (botón "Simular" habilitado).

### Cambiado
- `Rational` con camino rápido en `Long` y redondeo único del importe por ronda: sesiones ≈ 10 veces más rápidas,
  mismos resultados exactos.
- Camino rápido sin asignaciones en sesiones sin En Prison, verificado contra el liquidador general.

## [0.3.0] — Fase 3: estrategias — 2026-12-20

### Añadido
- `core-strategies`: motor declarativo de progresiones (origen del importe: multiplicador, secuencia, línea
  Labouchère, fracción del capital, recuperación; reglas condición→acciones; topes propios con política),
  reglas de sesión (capital, unidad, paso, objetivo, límite de pérdida, tiradas, rondas, límites de mesa, políticas),
  motivos de fin, definición de estrategia A+B+C, ficha calculada (VE exacto, secuencias ante pérdidas/aciertos,
  capital necesario), descripción textual de programas.
- Biblioteca de exactamente 50 entradas (15 distribuciones, 5 sectores, 30 sistemas) con origen, reglas,
  comportamiento ante ganar/perder/empatar/retener, verificación y referencias.
- `core-simulation`: `SessionRunner` con fuentes de tiradas fija y aleatoria, resolución de prisiones antes de la
  siguiente apuesta, ruina / capital insuficiente / límite de mesa / objetivo / límite de pérdida / tiradas /
  rondas / estrategia / secuencia agotada / detención manual.
- `core-import-export`: JSON estricto propio y formato `kbrl-strategy` v1 (estrategia o colección).
- App 0.3.0: biblioteca con búsqueda y filtros, ficha completa con sesión de prueba reproducible, editor universal
  (distribuciones, diseñador de reglas, sesión) con validación en vivo, guardado local, importación y exportación.

## [0.2.0] — Fase 2: paños — 2026-12-20

### Añadido
- App Android (`android-app`): Kotlin, Jetpack Compose, Material 3, minSdk 26, sin permisos.
- Pantalla principal con los 8 módulos; los no desarrollados indican su fase sin mostrar datos ficticios.
- Editor de apuestas: paño clásico y minimalista matemático sobre la misma geometría; colocar, retirar y cambiar
  importe de fichas (pulsación larga), zoom, desplazamiento, deshacer, rehacer, limpiar, repetir, duplicar,
  guardar y cargar; números cubiertos resaltados; modo "Analizar número" con ganadoras, perdedoras, retenidas
  y resultado; panel de análisis exacto (probabilidades, valor esperado, varianza, distribución de resultados,
  aviso de estrategia engañosa); orientación vertical u horizontal automática y diseño adaptable a tablets.
- Biblioteca: las 15 distribuciones estudiadas y los sectores con su análisis exacto, cargables en el editor.
- Configuración: tema claro/oscuro/automático, estilo de paño, animaciones, reglas por defecto, moneda
  (predefinidas y personalizada).
- Núcleo: `TableGeometry` (zonas, transformaciones de pantalla, detección de toques), `LayoutEditor`
  (historial acotado, migración entre ruedas), `LayoutCodec` (formato de guardado). Orden de casillas 0, 00, 1…36.
- CI: pruebas de interfaz, APK de depuración como artefacto, capturas de la interfaz y APK de distribución sin firmar.

## [0.1.0] — Fase 1: núcleo — 2026-12-20

### Añadido
- Proyecto Gradle multimódulo con núcleo en Kotlin puro y CI en GitHub Actions.
- `core-math`: `Rational` exacto (BigInteger), `Money` en punto fijo de 10⁻⁶ con control de desbordamiento,
  `CurrencySpec` (unidades virtuales, ARS, USD, EUR y personalizadas), `ExactLinearSolver`.
- `core-roulette`: cilindros de un cero y doble cero con su orden físico; reglas europea, americana, francesa,
  La Partage y En Prison (pierde con segundo cero, permanece retenida, por niveles); catálogo geométrico de
  157/161 posiciones reglamentarias; liquidación con estado de prisión; análisis exacto por número y
  distribución completa de resultados; modelo de ruedas experimentales; distribución precompilada para
  simulación masiva.
- `core-statistics`: Welford con combinación de bloques, intervalo de Wilson, χ² de bondad de ajuste,
  gamma incompleta, normal y percentiles.
- `core-simulation`: xoshiro256** con siembra SplitMix64, enteros acotados sin sesgo (Lemire), muestreo
  exacto por pesos enteros, instantáneas de estado para reanudar.
- `core-strategies`: modelo declarativo de distribuciones, las 15 distribuciones estudiadas, Voisins du Zéro,
  Tiers du Cylindre, Orphelins, Jeu Zéro y vecinos.
- `core-import-export`: importación estricta de secuencias de texto con registro de errores.
- `core-data`: descriptor de experimento reproducible y estimación de almacenamiento.
- 66 pruebas automatizadas (ver docs/SEGUIMIENTO.md).
