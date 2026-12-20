# KB ROULETTE LAB — by Castro Labs

Laboratorio matemático para investigar, simular y comparar sistemas de apuestas y martingalas de ruleta.
**No es un casino**: no hay dinero real, depósitos, retiros, cuentas ni conexiones externas. Funciona sin conexión.

> Las simulaciones son modelos estadísticos. Los resultados pasados no garantizan resultados futuros.
> Ninguna progresión ni distribución de fichas modifica la esperanza matemática de una ruleta equilibrada.

## Estado

Fase 1 (núcleo) completada. Ver [docs/SEGUIMIENTO.md](docs/SEGUIMIENTO.md) para el estado detallado, las
pruebas y las tareas pendientes. La aplicación Android empieza en la Fase 2.

## Estructura

| Módulo | Contenido |
|---|---|
| `core-math` | Racionales exactos, dinero en punto fijo, monedas configurables, resolución lineal exacta |
| `core-roulette` | Casillas, cilindros (orden físico), reglas (europea, americana, francesa, La Partage, En Prison), catálogo geométrico de apuestas, liquidación y motor analítico exacto |
| `core-statistics` | Estadísticas incrementales, Wilson, χ², funciones especiales, percentiles |
| `core-simulation` | Generador xoshiro256** versionado, muestreo exacto de casillas, versión del motor |
| `core-strategies` | Distribuciones de fichas declarativas, 15 distribuciones estudiadas, sectores del cilindro |
| `core-data` | Modelos de experimento y modalidades de almacenamiento |
| `core-import-export` | Importación de secuencias (0 y 00 diferenciados) con registro de errores |

Todo el núcleo es Kotlin puro (sin APIs de Android) para reutilizarlo en la futura versión de Windows.
Ver [docs/ARQUITECTURA.md](docs/ARQUITECTURA.md).

## Compilar y probar

Requiere JDK 17 o superior.

```bash
./gradlew check
```

## Documentación

- [Seguimiento del proyecto](docs/SEGUIMIENTO.md)
- [Arquitectura](docs/ARQUITECTURA.md)
- [Decisiones técnicas](docs/DECISIONES.md)
- [Reglas implementadas](docs/REGLAS.md)
- [Bibliografía y estado de verificación](docs/BIBLIOGRAFIA.md)
- [Registro de cambios](CHANGELOG.md)
