# Registro de decisiones técnicas

Decisiones menores tomadas de forma autónoma (sección 29). Las que afecten al alcance, costes o arquitectura
se consultan con el propietario.

| ID | Decisión | Motivo |
|---|---|---|
| D-001 | Núcleo como módulos Kotlin/JVM puros (no Kotlin Multiplatform por ahora) | Android y Compose Desktop son JVM: se reutilizan sin cambios y con menor complejidad de compilación. Migración a KMP posible si hiciera falta un destino no JVM. |
| D-002 | Bytecode Java 17; prohibido usar APIs del JDK no disponibles en Android API 26 | Compatibilidad con Android 8 sin desugaring adicional. |
| D-003 | `Money` = entero de 64 bits en micro-unidades (10⁻⁶); monedas con hasta 4 decimales; sin redondeo implícito | Exactitud monetaria y rendimiento. Con ≤ 4 decimales la mitad de La Partage siempre es exacta. Los redondeos (progresiones porcentuales) serán explícitos y configurables. |
| D-004 | Análisis con `Rational` sobre `BigInteger` | Probabilidades, valores esperados y varianzas exactos; `Double` solo para presentar o para magnitudes irracionales. |
| D-005 | Generador xoshiro256** 1.0, siembra con SplitMix64, enteros acotados por el método de Lemire, muestreo de ruedas experimentales con pesos enteros acumulados | Calidad estadística documentada, rapidez, sin sesgo de módulo ni redondeo flotante. Versionado en `Xoshiro256StarStar.ALGORITHM_ID`. Verificado contra la implementación de referencia en C. |
| D-006 | Casilla 00 = índice 37 | 0 y 00 nunca se confunden y caben en un `IntArray`. |
| D-007 | Cambiar de moneda solo cambia la representación | Requisito 7: sin cotizaciones externas. |
| D-008 | En Prison con tres variantes configurables: pierde con segundo cero, permanece retenida (por defecto), por niveles (1..8). Resolución exacta por cadena de Markov absorbente | Reglas variables entre casinos; exactitud sin contar fichas retenidas como pérdidas. |
| D-009 | El catálogo americano incluye 0-2, 00-2 y el trío 0-00-2 | Existen en paños americanos habituales; queda pendiente una opción para desactivarlas según casino. |
| D-010 | Importes por defecto de las distribuciones: "retorno bruto uniforme" (36 unidades por número cubierto) | Muestra la equivalencia matemática entre distribuciones con igual cobertura (sección 9). Editable. |
| D-011 | Coordenadas abstractas del paño (cuadrícula 12×3, cero en x ∈ [−1, 0]) | Un solo modelo geométrico para ambos estilos de paño, orientaciones y tamaños de pantalla. |
| D-012 | Importación estricta: solo "0", "00" y 1..36 sin ceros a la izquierda; errores registrados con línea y columna | Evita confundir 0 y 00 y no descarta datos en silencio. |
| D-013 | `core-data` contiene modelos e interfaces puras; la implementación Room irá en la capa Android | Mantiene el núcleo sin Android; la versión de escritorio podrá usar Room KMP o SQLDelight. |
| D-014 | El módulo `android-app` empieza en la Fase 2 | La Fase 1 se limitó al núcleo verificable. |
| D-015 | Las fichas encarceladas simultáneamente se analizan de forma conjunta | Comparten las tiradas siguientes: sus resultados están correlacionados (p. ej. rojo y negro). |
| D-016 | Las pruebas que comparan simulación con valores analíticos usan semilla fija y tolerancia de 5 errores estándar | Pruebas deterministas, con justificación estadística (≈ 5,7·10⁻⁷ de falso fallo para una implementación correcta). |
| D-017 | Versiones: Kotlin 2.2.21, AGP 8.13.2, Compose BOM 2025.10.01, compileSdk/targetSdk 36, minSdk 26 | Versiones estables y compatibles con Gradle 8.14; se evitaron las más recientes (AGP 9) para no forzar Gradle 9 en esta fase. |
| D-018 | Sin librerías de navegación ni de iconos ampliados; navegación por estado con `BackHandler` | Menos dependencias y APK más ligera; 9 pantallas no lo justifican. |
| D-019 | Configuración y distribuciones guardadas en SharedPreferences (provisional) | Sin dependencias adicionales hasta la base de datos Room de la Fase 7; el formato `LayoutCodec v1` se conservará. |
| D-020 | Detección de toques: intersecciones y bordes a menos de 0,22 celdas tienen prioridad; si no, pleno o recuadro exterior | Comportamiento de un paño real; el zoom permite precisión en pantallas pequeñas. |
| D-021 | Orientación automática del paño: vertical en pantallas altas (cero arriba, 1-2-3 de izquierda a derecha), horizontal en apaisadas | Aprovecha la pantalla en teléfonos y tablets. |
| D-022 | En las apuestas exteriores la ficha se dibuja desplazada dentro de su recuadro para no tapar la etiqueta; en el estilo minimalista las fichas son más pequeñas | Legibilidad. Es una función única (`TableViewport.chipPx`) para ambos estilos: la apuesta y el toque no cambian. |
| D-023 | Pruebas de interfaz con Robolectric y capturas con Roborazzi (solo dependencias de prueba) | Permiten verificar la interfaz y ver los paños sin emulador; no se incluyen en la APK. |
| D-024 | Una "ronda" = apuesta + las tiradas sin apuesta necesarias para resolver las fichas en prisión; la progresión recibe el neto de la ronda completa (ganar/perder/empatar según su signo) | Las fichas retenidas no son pérdidas ni empates hasta resolverse; nunca hay dos apuestas nuevas con prisiones pendientes. Cada giro cuenta como tirada. |
| D-025 | Progresiones como programas declarativos (`ProgressionProgram`): origen del importe + reglas condición→acciones, evaluadas en orden (se aplica la primera que se cumple) | Estado finito y validable; sin código del usuario; la estrategia solo ve resultados ya liquidados. |
| D-026 | Multiplicador exacto en racionales; el importe se redondea al paso de ficha, mitad hacia arriba (fracción del capital: hacia abajo) | Redondeo explícito y reproducible; nunca se apuesta más capital del permitido por la fracción. |
| D-027 | Ruina = el capital no alcanza la apuesta base; capital insuficiente = alcanza la base pero no el paso de la progresión | Sección 14 exige distinguirlos. Las políticas permiten detener o reiniciar la progresión. |
| D-028 | Límites de mesa por posición (interior/exterior), total por tirada y mínimo por posición; políticas: detener, apostar el máximo o reiniciar | Comportamiento de mesa real; el mínimo nunca se "corrige" hacia arriba. |
| D-029 | Biblioteca: 15 distribuciones + 5 sectores (4 + vecinos del 0 ±2) + 30 sistemas; los sistemas usan rojo o docena para comparar progresiones sobre la misma apuesta | Exactamente 50 entradas; sin duplicados (verificado en pruebas). Lo no documentado se etiqueta como variante. |
| D-030 | Formato de intercambio JSON `kbrl-strategy` v1 con analizador propio estricto (límite 2 MB, profundidad 32, claves repetidas rechazadas) | Sin dependencias nuevas. Lo importado se marca siempre como creado por el usuario: un archivo externo no puede declararse "documentado". |
| D-031 | Estrategias del usuario guardadas como archivos JSON privados de la app (provisional hasta Room) | Mismo formato que la exportación; sin permisos. Importación/exportación con el selector de documentos del sistema. |
| D-032 | Semilla de la sesión i = finalizador SplitMix64 de (semilla maestra + (i+1)·φ) | Cada sesión es reproducible por sí sola y el resultado no depende del orden de ejecución ni del número de hilos |
| D-033 | Simulación masiva por bloques contiguos combinados en orden de índice; tamaño de bloque derivado solo de la configuración | Pausa (entre bloques), cancelación (se descarta el bloque en curso) y paralelismo sin cambiar el resultado. Las sumas monetarias son exactas (BigInteger); medias y varianzas en coma flotante (Welford/Chan) pueden variar en el último decimal si cambia el tamaño de bloque |
| D-034 | Límite de 10⁸ tiradas por simulación (sesiones × tope por sesión); aviso de "modo investigación" por encima de 10⁷ | Sección 13: 10⁷ como uso habitual, 10⁸ como investigación. Un tope por sesión evita que una estrategia sin límite de tiradas no termine |
| D-035 | Sesión en vivo (`LiveSession`): la apuesta se decide y se muestra antes de generar la tirada; la animación de la ruleta solo representa un resultado ya decidido | La estrategia nunca accede a resultados futuros (sección 24); la animación no altera la aleatoriedad |
| D-036 | Camino rápido en sesiones: retorno bruto precalculado por casilla en medias unidades, sin En Prison | Exactitud idéntica al liquidador general (probado en las 50 entradas); con En Prison o importes de micras impares se usa el liquidador |
| D-037 | `Rational` usa aritmética `Long` cuando numerador y denominador caben en 31 bits | Mismo resultado exacto; las progresiones evalúan racionales en cada ronda y esto multiplicó por ~10 la velocidad de sesiones |
| D-038 | El importe de cada ronda se redondea una sola vez: multiplicador × unidad / paso, con el modo de redondeo de la estrategia, en aritmética entera | Evita el doble redondeo (decimal intermedio + paso) y es más rápido |
