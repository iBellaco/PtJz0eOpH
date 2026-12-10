# Auditoría de Coach 0.0.17 (1415)

## Corrección del overlay de selección manual

- La confirmación de un campeón aliado o rival ya no intenta abrir un diálogo
  de ventana del sistema desde el servicio del overlay. Ahora se dibuja dentro
  de la misma ventana Compose, evitando el cierre por falta de token de
  actividad (`BadTokenException`).
- Se mantienen la confirmación explícita, el Auto-Scan detenido y la
  eliminación de duplicados al aplicar la selección.
- La mutación manual queda protegida contra carreras entre la interfaz y un
  resultado tardío del escáner, con validación de slot e identidad.
- Se añadieron etiquetas de prueba para los slots, campeones del selector y
  botones de confirmación.

## Flujo de validación

- El runner de regresiones JVM ahora reintenta una descarga transitoria de
  dependencias hasta cuatro veces con espera acotada de 5, 15 y 30 segundos.
  El fallo rojo anterior fue un `HTTP 429 Too Many Requests` de Maven Central
  al resolver Robolectric, antes de ejecutar las aserciones.
- Si una dependencia falla tras todos los reintentos, el runner conserva el
  error; en esta revisión la prueba dirigida terminó correctamente.

## Verificación

- `git diff --check`.
- `python3 -m py_compile tools/run-jvm-regression.py`.
- `:app:compileDebugKotlin` completó correctamente.
- `:app:testDebugUnitTest --tests com.example.LiteRTViewerNavigationTest
  --tests com.example.DraftAutoStopTest` completó correctamente, incluyendo
  la confirmación manual aliada y rival.
- La validación completa del proyecto queda a cargo del único flujo de GitHub
  Actions que se lanzará para esta revisión.
