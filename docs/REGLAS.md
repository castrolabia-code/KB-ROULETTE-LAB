# Reglas implementadas

## Cilindros

| Cilindro | Casillas | Orden físico (sentido horario desde el cero) |
|---|---|---|
| Un cero (europea, francesa) | 37 | 0 32 15 19 4 21 2 25 17 34 6 27 13 36 11 30 8 23 10 5 24 16 33 1 20 14 31 9 22 18 29 7 28 12 35 3 26 |
| Doble cero (americana) | 38 | 0 28 9 26 30 11 7 20 32 17 5 22 34 15 3 24 36 13 1 00 27 10 25 29 12 8 19 31 18 6 21 33 16 4 23 35 14 2 |

Comprobaciones automáticas: cada orden es una permutación de las casillas; los colores alternan; en el cilindro
americano los números n y n+1 (n impar) están enfrentados, igual que 0 y 00.

Rojos: 1 3 5 7 9 12 14 16 18 19 21 23 25 27 30 32 34 36.

## Pagos (netos, X:1)

| Apuesta | Números | Pago | Notas |
|---|---|---|---|
| Pleno | 1 | 35 | |
| Caballo | 2 | 17 | |
| Calle / trío con cero | 3 | 11 | |
| Cuadro / primeros cuatro (0-1-2-3) | 4 | 8 | Primeros cuatro solo en un cero |
| Cinco números (0-00-1-2-3) | 5 | 6 | Solo doble cero. Excepción: VE −3/38 |
| Seisena | 6 | 5 | |
| Docena / columna | 12 | 2 | |
| Rojo, negro, par, impar, 1-18, 19-36 | 18 | 1 | Afectadas por La Partage / En Prison |

La devolución bruta de una apuesta ganadora es importe × (pago + 1). El motor distingue siempre pago neto y
devolución bruta.

## Reglas del cero para apuestas sencillas

- **Estándar**: pierden.
- **La Partage**: se devuelve la mitad. VE −1/74.
- **En Prison**: la apuesta queda retenida (no es pérdida definitiva). En la siguiente tirada:
  acierta → se devuelve sin pago; falla → se pierde; otro cero → según variante:
  - *Pierde con segundo cero*: VE −19/1369.
  - *Permanece retenida* (por defecto): repite hasta un número distinto de cero. VE −1/74.
  - *Por niveles (máx. L)*: cada cero baja un nivel (superar L la pierde) y cada acierto sube uno; se libera al salir
    del nivel 1. L = 1 equivale a "pierde con segundo cero". L = 2: VE −685/49987.

Si se configuran sobre un cilindro de doble cero, 0 y 00 activan la regla por igual.

## Geometría del paño

Coordenadas abstractas compartidas por ambos estilos: el número n ocupa [c, c+1] × [r, r+1] con c = (n−1)/3 y
r = (n−1) % 3. Plenos, caballos y cuadros se colocan en el centro de los números cubiertos; calles y seisenas en el
borde exterior (y = 0); el cero ocupa x ∈ [−1, 0].

Posiciones reglamentarias: 157 en un cero (37 plenos, 60 caballos, 12 calles, 2 tríos, 22 cuadros, primeros cuatro,
11 seisenas, 12 exteriores) y 161 en doble cero (38 plenos, 62 caballos, 12 calles, 3 tríos, 22 cuadros, cinco números,
11 seisenas, 12 exteriores).

## Sectores (cilindro europeo)

| Sector | Números | Fichas |
|---|---|---|
| Voisins du Zéro | 17 (22 … 25 pasando por 0) | 9: trío 0-2-3 ×2, cuadro 25-26-28-29 ×2, caballos 4-7, 12-15, 18-21, 19-22, 32-35 |
| Tiers du Cylindre | 12 (27 … 33) | 6 caballos: 5-8, 10-11, 13-16, 23-24, 27-30, 33-36 |
| Orphelins | 8 (17, 34, 6 y 1, 20, 14, 31, 9) | 5: pleno 1, caballos 6-9, 14-17, 17-20, 31-34 |
| Jeu Zéro | 7 (12, 35, 3, 26, 0, 32, 15) | 4: caballos 0-3, 12-15, 32-35, pleno 26 |
| Vecinos | n ± k | Plenos |

Las pruebas comprueban que cada sector coincide con su arco del cilindro y que Voisins + Tiers + Orphelins cubren
las 37 casillas sin solaparse. Pendiente: contrastar las composiciones con reglamentos oficiales (ver bibliografía).
