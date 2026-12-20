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
| D-014 | El módulo `android-app` empieza en la Fase 2 | El contenedor de desarrollo no tiene Android SDK; la Fase 1 se limita al núcleo verificable. |
| D-015 | Las fichas encarceladas simultáneamente se analizan de forma conjunta | Comparten las tiradas siguientes: sus resultados están correlacionados (p. ej. rojo y negro). |
| D-016 | Las pruebas que comparan simulación con valores analíticos usan semilla fija y tolerancia de 5 errores estándar | Pruebas deterministas, con justificación estadística (≈ 5,7·10⁻⁷ de falso fallo para una implementación correcta). |
