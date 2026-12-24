# Manual de usuario — KB ROULETTE LAB

> Herramienta de estudio matemático. No hay dinero real. Las simulaciones son modelos y los resultados pasados
> no garantizan resultados futuros.

## Pantalla principal

Ocho módulos. Los que muestran una etiqueta "Fase N" todavía no están disponibles y lo indican sin datos
ficticios. Disponibles hoy: **Biblioteca**, **Editor de apuestas** y **Configuración**.

## Editor de apuestas

### Reglas
El selector de la barra superior elige la mesa: Europea, Americana, Francesa, La Partage, En Prison (la ficha
retenida permanece) o En Prison (se pierde con un segundo cero). Al cambiar entre ruletas de uno y dos ceros se
conservan las apuestas que existen en ambas y se avisa cuántas se retiraron.

### Colocar fichas
1. Elija el valor de ficha en la bandeja dorada.
2. Con el modo **Colocar**, toque el paño:
   - en el centro de un número → pleno;
   - sobre la línea entre dos números → caballo;
   - en el cruce de cuatro números → cuadro;
   - en el borde exterior de una fila de tres → calle; en el cruce del borde → seisena;
   - junto al cero → caballos, tríos y primeros cuatro (o cinco números en la americana);
   - en los recuadros exteriores → docenas, columnas y apuestas sencillas.
3. Tocar de nuevo la misma posición suma otra ficha a esa apuesta.

Use dos dedos para ampliar y desplazar el paño; **Ajustar** vuelve a la vista completa.

### Editar y retirar
- **Pulsación larga** sobre una ficha: escribir un importe nuevo sin retirar la apuesta, o retirarla.
- Modo **Retirar**: cada toque retira la apuesta tocada.
- **Deshacer / Rehacer**, **Limpiar**, **Repetir** (recupera la última distribución limpiada), **×2 Duplicar**
  (duplica todos los importes), **Guardar** y **Cargar** distribuciones con nombre.

### Analizar
- El resumen inferior (o el panel lateral en pantallas anchas) muestra el análisis **exacto** de una ronda: total
  apostado, números cubiertos, probabilidades de acertar, de beneficio, de pérdida y de empate, valor esperado,
  retorno por unidad, desviación estándar, beneficio y pérdida máximos y la distribución de resultados.
  Las fracciones son exactas; "≈" indica un valor redondeado solo para mostrarlo.
- Modo **Analizar número**: toque un número para ver qué apuestas ganan, pierden, devuelven la mitad (La Partage)
  o quedan retenidas (En Prison), y el resultado. Con En Prison también se muestra el resultado esperado
  valorando las fichas retenidas.
- El aviso ⚠ aparece cuando una distribución gana a menudo pero su esperanza es negativa.

### Estilos de paño
- **Clásico**: fieltro verde, casillas rojas y negras, fichas de casino.
- **Minimalista matemático**: diseño limpio; cada número muestra el resultado neto que produciría.

Ambos usan la misma geometría y los mismos cálculos: cambiar de estilo no cambia ninguna apuesta ni resultado.

## Biblioteca

50 entradas: 15 distribuciones estudiadas, 5 sectores y 30 sistemas de progresión (martingalas, D'Alembert,
Fibonacci, Labouchère, Paroli, Oscar's Grind, 1-3-2-6 y otros). Use **Buscar** y los filtros por categoría.
**Nueva** abre el editor de estrategias; **Importar** lee un archivo `.json`; **Exportar mías** guarda todas sus
estrategias en un archivo.

### Ficha de estrategia

Muestra categoría y nivel de verificación (documentada, variante, definición matemática o del usuario), origen,
la distribución (A, con **Ver en el paño**), la progresión (B) en forma de reglas, las reglas de sesión (C), el
resultado matemático exacto (probabilidad de ronda ganadora y retorno esperado por unidad, que fija la ruleta y no
la progresión), las secuencias monetarias ante pérdidas y aciertos seguidos, el capital que exigen y una **sesión
de prueba** con semilla visible (un ejemplo reproducible, no una estimación). Las entradas de la biblioteca no se
modifican: **Editar una copia** crea una estrategia propia.

### Editor de estrategias

- **A · Distribución**: una o más distribuciones (de la biblioteca o **Desde el paño actual**: las fichas del paño
  se convierten en unidades usando el máximo común divisor de los importes).
- **B · Progresión**: origen del importe (multiplicador, secuencia, línea Labouchère, fracción del capital o
  recuperación), objetivo del ciclo, topes y **reglas**: cada regla tiene una condición (gana, pierde, empata, con
  racha mínima y beneficio de ciclo opcional; beneficio del ciclo; multiplicador; posición) y acciones (sumar,
  multiplicar, fijar, mínimo, avanzar/retroceder en la secuencia, tachar/anotar en la línea, cambiar de
  distribución, reiniciar, detener). Se aplica la primera regla que se cumple tras cada ronda.
- **C · Sesión**: capital, unidad, paso de redondeo, objetivo, límite de pérdida, tiradas, rondas, límites de mesa y
  qué hacer al superarlos o si el capital no alcanza.

El cartel superior indica si la estrategia es válida; **Guardar** solo se habilita entonces. Las estrategias son
datos: la app nunca ejecuta código importado y ninguna regla puede ver tiradas futuras.

## Simulador

El simulador tiene tres pestañas. Ninguna usa dinero real: todo se expresa en unidades virtuales o en la moneda
de presentación elegida.

### Ruleta 2D
- Pulse **Girar** para obtener una tirada con el generador, o escriba un número y pulse **Usar número** para
  introducir resultados manualmente (por ejemplo, para reproducir una secuencia).
- El resultado se decide antes de la animación; si las animaciones están desactivadas en Configuración, el giro es
  inmediato. La semilla permite repetir exactamente la misma serie.
- Elija una **estrategia** para jugarla en vivo: antes de cada tirada se muestra la próxima apuesta, el valor por
  unidad, la banca y el estado de la progresión (multiplicador, paso, línea, rachas); tras cada ronda, su resultado.
- **Automático** gira de forma continua; **Pausar** lo detiene y **Continuar** lo reanuda. **Finalizar** termina la
  sesión. La velocidad de la animación (lenta, normal, rápida) se elige en Configuración; no afecta al resultado.
- El **paño** muestra la apuesta jugada con sus fichas, el número ganador y las apuestas ganadoras resaltadas.
- Debajo aparecen las estadísticas de la sesión en curso y la evolución del capital.

### Sesiones masivas
- Desde la ficha de una estrategia pulse **Simular muchas sesiones…**, o elija la estrategia en la pestaña.
- Indique el número de sesiones, el tope de tiradas por sesión y la semilla. El total máximo es de 100 millones de
  tiradas; por encima de 10 millones se avisa de **modo investigación** (puede tardar y gastar batería).
- **Pausar** detiene la simulación al terminar el bloque en curso sin perder nada; **Reanudar** continúa;
  **Cancelar** la descarta. El resultado con la misma semilla es siempre el mismo, aunque se pause.
- Durante la ejecución se indica el tiempo restante estimado (orientativo).
- Los resultados muestran los motivos de fin de las sesiones, el porcentaje de sesiones con ganancia y la
  probabilidad de ruina con intervalos de confianza de Wilson, el neto medio con su intervalo, percentiles,
  histograma y el **retorno observado por unidad apostada** junto al **retorno exacto de la regla**: ninguna
  progresión cambia este último.

### Tiradas masivas
- Desde el editor de apuestas pulse **Simular**: se simula la distribución del paño con apuesta plana.
- Se muestran las frecuencias por casilla frente a la esperada, la prueba χ² y la desviación del neto medio respecto
  del valor exacto, expresada en errores estándar.

## Estadísticas

El selector **Básico / Avanzado** aparece en cada informe (y en Configuración). Los dos modos usan exactamente los
mismos datos y cálculos: el Avanzado solo muestra más indicadores, intervalos y gráficos. Cambiar de modo no
reinicia ni recalcula ningún experimento. Toque un indicador con ⓘ para ver su explicación.

- **Sesión**: ejecuta una sesión completa de una estrategia y muestra la evolución del capital; en modo Avanzado,
  además, la evolución de las apuestas, el beneficio o pérdida por ronda, el drawdown y las rachas.
- **Sesiones masivas**: el último resultado del simulador, con histograma del resultado por sesión, filtros por
  motivo de fin y, en modo Avanzado, distribución acumulada, distribución de máximas pérdidas y retorno teórico
  frente a observado.
- **Tiradas masivas**: frecuencias por número y por color frente a las esperadas y, en modo Avanzado, rachas de
  color y la prueba χ².

Gráficos: toque un punto o una barra para ver su valor; pellizque o arrastre para ampliar y desplazar las series;
doble toque para restablecer. Con muchas rondas, cada tramo del gráfico muestra el mínimo y el máximo (franja) y el
último valor (línea), sin alterar las estadísticas. Los porcentajes de sesiones van acompañados de intervalos de
Wilson al 95 %. Recuerde que las rondas de una progresión no son independientes, que las muestras pequeñas son
poco fiables y que las pérdidas raras pero grandes pueden no aparecer en una simulación corta.

## Comparador

Compare de 2 a 16 estrategias (10 seleccionadas por defecto). Con **Comparación controlada** todas reciben la misma
secuencia de resultados en cada sesión, pero cada una conserva su capital, su estado, sus reglas y sus condiciones
de detención. La tabla compara capital final, retorno, probabilidad de beneficio, resultado medio, pérdida máxima,
volatilidad, drawdown, supervivencia, agotamiento, total apostado, objetivo alcanzado y capital requerido. Ordene
tocando un encabezado o con **Ordenar por**, y filtre por cualquier indicador con un mínimo y un máximo.

La app nunca declara una estrategia superior: todas tienen el retorno esperado por unidad apostada que fija la
regla, y un porcentaje alto de sesiones ganadoras suele ir acompañado de pérdidas raras pero grandes.

## Laboratorio de investigación

Herramientas para estudiar secuencias de tiradas. Las simulaciones son modelos estadísticos: los resultados pasados
no garantizan resultados futuros y las frecuencias recientes no son predicciones.

- **Datos**: importe tiradas pegando texto o desde un archivo TXT, CSV o JSON (solo 0, 00 y 1–36), o genere datos
  simulados con un perfil de rueda y una semilla. Cada conjunto se marca como histórico, manual o simulado, y esa
  etiqueta aparece en todos los análisis.
  - TXT: números separados por espacios, comas, «;» o saltos de línea. Una línea puede empezar con una fecha
    (`2026-12-24 21:30 17` o `24/12/2026 21:30;17`); una línea `rueda: Mesa 1` asigna esa rueda a las siguientes.
    Las líneas que empiezan por `#` se ignoran.
  - CSV: con cabecera (columnas número/resultado, fecha, hora, rueda/mesa) o sin ella (`fecha;número;rueda` o solo
    números). Se detecta el separador.
  - JSON: una lista de números o textos (`["0","00",17]`), una lista de objetos (`{"numero":17,"fecha":"…","rueda":"A"}`)
    o un archivo exportado por la app.
  - Si hay varias ruedas se crea un conjunto por rueda. Las tiradas fechadas fuera de orden se ordenan por fecha y se
    avisa. Los valores rechazados se guardan en el **registro de importación** (línea y columna), visible tras importar
    y exportable con el conjunto.
  - Exportar conjunto: CSV (Excel) o JSON reimportable.
- **Perfiles de rueda**: pesos por casilla. Puede estimarlos de un conjunto (con suavizado) o definir una rueda
  experimental a mano («17:2, 0:3»). Un perfil puede usarse como modelo esperado de los análisis, para generar datos y
  en el laboratorio de sensibilidad.
- **Frecuencias**: por número, color, paridad, mitades, docenas, columnas y sectores del cilindro, con la frecuencia
  esperada, intervalos de Wilson, desviaciones tipificadas y la prueba χ².
- **Rachas y retrasos**: rachas de color, paridad y mitades (y de ganar/perder de la apuesta colocada en el editor),
  con la probabilidad de ver una racha así de larga; retrasos de aparición por número y categoría. Un número
  retrasado no tiene más probabilidad de salir.
- **Independencia**: matrices de transición y autocorrelaciones con sus pruebas.
- **Sesgos**: divide los datos en exploración y validación, elige candidatos en la primera y los contrasta en la
  segunda con corrección por comparaciones múltiples. Indica cuántas tiradas harían falta para detectar sesgos de
  distinto tamaño.
- **Máquina del tiempo**: reproduce exactamente cómo habría reaccionado una estrategia ante la secuencia, en una
  sesión o en sesiones consecutivas.
- **Resistencia**: ejecuta una estrategia ante secuencias desfavorables (siempre el peor resultado, rachas perdedoras
  al inicio o tardías, ráfagas de ceros, alternancia) con varios capitales y máximos de mesa.
- **Sensibilidad**: misma estrategia y mismas secuencias cambiando un parámetro (capital, unidad, objetivo, límite de
  pérdida, máximo de mesa o tiradas por sesión).
- **Detector de falsas estrategias**: en sesiones masivas, comparador y sensibilidad, avisa cuando una estrategia gana
  a menudo pero con valor esperado negativo y pérdidas raras y grandes que dominan el resultado.

## Guardar y exportar resultados

Debajo de los resultados de sesiones masivas, tiradas masivas, la sesión detallada de Estadísticas y el comparador
aparece **Guardar y exportar**:

- **Guardar en el historial**: nombre, etiquetas y modalidad de almacenamiento, con el tamaño aproximado de cada una
  antes de elegir:
  - *Resumen* (por defecto): parámetros, semilla e indicadores; unos pocos kilobytes.
  - *Muestreo*: además, una fila de cada N (sesiones, rondas o tiradas).
  - *Registro completo*: todas las filas (hasta 20 millones; más allá use el muestreo).
  Las filas se obtienen repitiendo el experimento con la misma semilla, así que pueden tardar como la simulación.
- **Exportar**: CSV de indicadores (se abre directamente en Excel: «;» y coma decimal), informe PDF (metadatos,
  indicadores, gráficos y avisos), JSON del experimento y cada gráfico en PNG. El comparador añade un CSV comparativo.
  Todo informe incluye estrategia, parámetros, semilla, versión del motor y reglas.
- En el editor de apuestas, **Imagen PNG** guarda el paño con las fichas.

Las tareas largas muestran una barra de progreso y se pueden cancelar. Los archivos se guardan donde elija con el
selector del sistema: la app no necesita permisos de almacenamiento.

## Historial

Lista de experimentos guardados con búsqueda (nombre, estrategia, reglas, etiquetas, notas o semilla), filtros por
tipo, favoritos y etiquetas. En cada experimento puede cambiar nombre, etiquetas y notas, marcarlo como favorito,
exportarlo (CSV, PDF, JSON, filas guardadas o registro completo generado por bloques) y **Repetir y verificar**: se
vuelve a ejecutar y se comprueba que el resultado coincide exactamente con el guardado. Si el experimento se creó con
otra versión del motor, se avisa. También puede exportar todo el historial (CSV o JSON) e importar experimentos de otro
dispositivo.

En la biblioteca, la estrella marca estrategias favoritas; el filtro «★ Favoritos» las muestra solas.

## Configuración

Tema (automático, claro, oscuro), estilo de paño, animaciones y su velocidad, modo de estadísticas, reglas por defecto y moneda. Puede definir una
moneda personalizada (símbolo, decimales y denominaciones de fichas). Cambiar de moneda solo cambia la
representación: no se convierten importes.

**Almacenamiento y copia de seguridad**: espacio usado, crear una copia (configuración, estrategias personalizadas,
favoritos, distribuciones del paño, perfiles de rueda, datos importados e historial sin filas) y restaurarla. Al
restaurar se añaden o reemplazan elementos por identificador; no se borra nada. También puede borrar el historial.
