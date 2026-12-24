# KB ROULETTE LAB — by Castro Labs

Laboratorio matemático para investigar, simular y comparar sistemas de apuestas y martingalas de ruleta.
**No es un casino**: no hay dinero real, depósitos, retiros, cuentas ni conexiones externas. Funciona sin conexión.

> Las simulaciones son modelos estadísticos. Los resultados pasados no garantizan resultados futuros.
> Ninguna progresión ni distribución de fichas modifica la esperanza matemática de una ruleta equilibrada.

## Estado

Fases 1 (núcleo), 2 (paños y editor) 3 (estrategias: motor de progresiones, biblioteca de 50 entradas, editor universal) 4 (simulación: ruleta 2D, sesiones masivas, tiradas masivas) 5 (estadísticas Básico/Avanzado, gráficos, comparador) 6 (laboratorio de investigación) y 7 (almacenamiento local, historial, importación y exportación CSV/JSON/PDF/PNG, copia de seguridad) completadas. Ver [docs/SEGUIMIENTO.md](docs/SEGUIMIENTO.md) para el
estado detallado, las pruebas y las tareas pendientes. Manual: [docs/MANUAL_USUARIO.md](docs/MANUAL_USUARIO.md).

## Estructura

| Módulo | Contenido |
|---|---|
| `core-math` | Racionales exactos, dinero en punto fijo, monedas configurables, resolución lineal exacta |
| `core-roulette` | Casillas, cilindros (orden físico), reglas (europea, americana, francesa, La Partage, En Prison), catálogo geométrico de apuestas, liquidación y motor analítico exacto |
| `core-statistics` | Estadísticas incrementales, Wilson, χ², funciones especiales, percentiles, series reducidas para gráficos, rachas |
| `core-simulation` | Generador xoshiro256** versionado, muestreo exacto de casillas, versión del motor |
| `core-strategies` | Distribuciones de fichas declarativas, 15 distribuciones estudiadas, sectores del cilindro |
| `core-data` | Modelos de experimento y modalidades de almacenamiento |
| `core-import-export` | Importación de secuencias (0 y 00 diferenciados) con registro de errores, formato de distribuciones |
| `android-app` | App Android: Compose + Material 3, paños, editor, biblioteca, configuración |

Todo el núcleo es Kotlin puro (sin APIs de Android) para reutilizarlo en la futura versión de Windows.
Ver [docs/ARQUITECTURA.md](docs/ARQUITECTURA.md).

## Compilar y probar

Requiere JDK 17 o superior y, para la app, el Android SDK (plataforma 36) con `sdk.dir` en `local.properties`
o la variable `ANDROID_HOME`.

```bash
./gradlew check
```

```bash
./gradlew :android-app:assembleDebug
```

La APK queda en `android-app/build/outputs/apk/debug/`. GitHub Actions la publica como artefacto en cada ejecución.

## Documentación

- [Seguimiento del proyecto](docs/SEGUIMIENTO.md)
- [Arquitectura](docs/ARQUITECTURA.md)
- [Decisiones técnicas](docs/DECISIONES.md)
- [Reglas implementadas](docs/REGLAS.md)
- [Bibliografía y estado de verificación](docs/BIBLIOGRAFIA.md)
- [Registro de cambios](CHANGELOG.md)
