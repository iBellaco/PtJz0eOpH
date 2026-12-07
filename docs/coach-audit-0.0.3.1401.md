# Auditoría de Coach 0.0.3 (1401)

## Evidencia de detección

- Las capturas marcadas del informe de calibración conservan los nombres de los
  slots y ahora también muestran los baneos confirmados.
- Los nombres de baneos se resuelven desde el catálogo local y se presentan en
  leyendas ordenadas BA1–BA5 y BR1–BR5, vinculadas a los círculos dorados de la
  imagen. Los baneos no confirmados no se convierten en nombres inventados.
- Las capturas limpia y completa del informe mantienen su propósito: la limpia
  no dibuja el visor y la completa se toma cuando hay cinco campeones por lado.

## Diagnóstico operativo

- El diagnóstico automático y el botón de diagnóstico ya no capturan una imagen,
  no adjuntan Base64 y no incluyen coordenadas, viewport ni datos del draft.
- El reporte conserva métricas útiles de operación: estado del Auto-Scan,
  dimensiones del último frame, antigüedad, FPS del escáner, frames recibidos,
  procesados y omitidos, tiempos de procesamiento, batería, consumo observado,
  corriente, voltaje, potencia, memoria y estado térmico.
- La evidencia visual y las coordenadas quedan aisladas en el informe privado de
  calibración, que sigue siendo administrador-only.

## Información legal

- Se actualizaron los textos legales en español y portugués dentro de la app y
  en el sitio legal público para distinguir el diagnóstico operativo de la
  evidencia de calibración.
- La política ahora aclara que el diagnóstico no adjunta capturas ni
  coordenadas, que la inspección local opcional del décimo pick puede conservar
  recortes en caché, y que autorizar toda la pantalla puede exponer contenido
  visible de otras aplicaciones.
- La fecha visible del sitio legal se actualizó al 2026-12-07.

## Verificación

- `./gradlew :app:testDebugUnitTest --tests com.example.CalibrationEvidenceImageTest
  --tests com.example.LocalizationRegressionTest --tests
  com.example.AutomaticEvidencePolicyTest --tests
  com.example.DeviceDiagnosticQuotaTest --offline` pasa con Java 21.
- La prueba de evidencia comprueba que las dimensiones originales se conservan
  y que la leyenda de baneos se dibuja en la captura marcada.
- La batería completa local no se pudo cerrar porque el entorno offline no tenía
  el artefacto Robolectric de Android 16; la validación oficial debe ejecutarla.
- `git diff --check` pasa antes del push.
