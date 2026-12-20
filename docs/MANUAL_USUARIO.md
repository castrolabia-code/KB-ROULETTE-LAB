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

## Configuración

Tema (automático, claro, oscuro), estilo de paño, animaciones, reglas por defecto y moneda. Puede definir una
moneda personalizada (símbolo, decimales y denominaciones de fichas). Cambiar de moneda solo cambia la
representación: no se convierten importes.
