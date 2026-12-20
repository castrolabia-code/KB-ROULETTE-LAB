# Registro de cambios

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
