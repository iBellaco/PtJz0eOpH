# Perfil de calibración Vision Draft — Xiaomi 24122RKC7G

Perfil normalizado para el dispositivo Xiaomi `24122RKC7G` y la pantalla física `2400x1080`.
Las capturas alineadas `1920x864` y literal `1280x576` son alias del mismo perfil; no se comparte la calibración con otros modelos por coincidencia de resolución.

## Geometría

- Avatar global: diámetro `0.11`; columna aliada seleccionada `X=0.11875`; columna rival fija `X=0.909375`.
- Barra superior: `Y=0.052083332`; diámetro `0.0625`; quinto aliado `X=0.221875`; quinto rival `X=0.921875`.
- Slots aliados vacíos: `X=0.0921875`; los retratos seleccionados se miden individualmente alrededor de `X=0.11875`. `Y=[0.188, 0.324, 0.458, 0.591, 0.725]`.
- Slots rivales: `X=0.909375`; `Y=[0.1875, 0.31944445, 0.453125, 0.5868056, 0.7204861]`; diámetro `0.107`. La selección o el retrato no mueven estas cajas.

## Baneos

- Aliados: `X=[0.078125, 0.1140625, 0.15, 0.1859375, 0.221875]`.
- Rivales: `X=[0.778125, 0.8140625, 0.85, 0.8859375, 0.921875]`.
- Ambas filas: `Y=0.052083332` y diámetro `0.0625`. Los centros se separan 46 px en la captura de 1280×576.
- Ambos lados quedan marcados como `manual=true` para impedir que el detector de cabecera los redistribuya.

## Evidencia de referencia

La captura aportada validó Sylas aliado 1, Senna rival 1, Gwen rival 2 y Kog'Maw aliado 3. Los baneos confirmados fueron Riven aliado 1, Yunara aliado 5, Mordekaiser rival 2, Mel rival 3, Ekko rival 4 y Caitlyn rival 5. La evidencia literal fue `1280x576`, con SHA-256 `83f2552f0d45911b34e1ee15735c1e4ba523789d27c3b69c46488700a4e15841`.

## Corrección por capturas nuevas — 2026-12-05

El propietario aportó dos capturas del Xiaomi con Android 16/API 36 y pantalla física 2400×1080. La segunda, de 1280×576, muestra los cinco retratos superiores aliados aproximadamente en X=[100,146,192,238,284], los rivales en X=[996,1042,1088,1134,1180] y ambos grupos alrededor de Y=30. La columna rival de selección está alrededor de X=1164, con Y≈[108,184,261,338,415]; las cinco cajas del diagnóstico quedaban desplazadas a la izquierda. Los puestos aliados vacíos se ven cerca de X=118 y los retratos seleccionados cerca de X=152. Estas medidas visuales reemplazan el preset anterior de baneos irregulares y la columna rival móvil. La imagen original no está incorporada como fixture binario, por lo que la prueba en el dispositivo sigue siendo necesaria.

## Evidencia adicional de respaldo — 2026-11-20

Esta evidencia queda acumulada como referencia para la corrección de calibración
1.1.10.575. La imagen binaria no está disponible para incorporarla como fixture.

### Resultado observado

- La selección de campeones reportada coincide con la captura: Hwei aliado 1,
  Miss Fortune aliado 2, Amumu aliado 4; Lux rival 1, Ashe rival 2 y Nautilus
  rival 3.
- El problema reportado está concentrado en los baneos aliados; no usar estas
  identidades como nueva calibración hasta comparar la siguiente captura.
- Baneos detectados en esta lectura: Riven aliado 1 (0.89), Mordekaiser aliado
  5 (0.97), Vladimir rival 1 (0.96), Aurora rival 2 (0.95), Teemo rival 3
  (0.96), Yunara rival 4 (0.96) y Galio rival 5 (0.90).

### Evidencia de captura

- Dispositivo: Xiaomi 24122RKC7G; pantalla física `2400x1080`; Android 15/API 35.
- Captura alineada: `1920x864`; captura literal: `1280x576`; antigüedad indicada:
  `53 ms`.
- Perfil usado: `true_222`; viewport completo `1920x864`.
- El informe indica seis posiciones con identidad y siete baneos confirmados.
- La imagen original adjunta en la conversación no está disponible como archivo
  local en este entorno; queda pendiente incorporarla como recurso binario de
  respaldo cuando se vuelva a adjuntar como imagen/archivo.

### Estado

Respaldo textual guardado y utilizado junto con la referencia OPPO para probar
que las filas manuales de baneos no se redistribuyen con las columnas de picks.
La corrección de identidad de los baneos aliados sigue pendiente de una imagen
binaria comparable.
