# Auditoría de Coach 0.0.4 (1402)

## Cambios

- El escáner conserva la detección de rivales, pero marca el resultado como recuperación pendiente cuando no hay ningún aliado confirmado.
- En esa situación, Auto-Scan mantiene el ciclo activo y ejecuta una segunda lectura de las bandas de títulos del lado aliado con una región lateral ampliada y enmascarada. La recuperación solo acepta texto OCR de un campeón; no transforma retratos, líneas ni posiciones en identidades inventadas.
- Las capturas del informe de coordenadas conservan el ancho y alto del fotograma real. La codificación puede ajustar la calidad JPEG para respetar el límite de almacenamiento, pero rechaza cualquier resultado que cambie dimensiones.
- Al cerrar sesión se eliminan inmediatamente el tema exclusivo de la aplicación, el estilo Premium de navegación y las partículas Premium. La preferencia gratuita permanece disponible.
- La tarea automática de mantenimiento de cuentas pasa de una ejecución horaria a cada cinco minutos, que es el intervalo mínimo admitido por GitHub Actions. La tarea económica ya utilizaba cinco minutos.
- Se eliminó de `AGENTS.md` la obligación de entregar un resumen copiable para testers.

## Verificaciones

- Se añadieron pruebas de la regla de recuperación de un resultado rival sin aliados.
- Se añadió una prueba de restablecimiento de las selecciones visuales Premium al cerrar sesión.
- Se reforzó la prueba existente que decodifica la evidencia y comprueba que sus dimensiones coinciden con el fotograma original.
- Se mantiene la ruta separada de evidencia de coordenadas; el diagnóstico operativo continúa sin adjuntar capturas ni coordenadas.
