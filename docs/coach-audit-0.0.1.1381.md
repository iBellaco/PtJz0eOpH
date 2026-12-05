# Auditoría Coach 0.0.1 · código 1381

## Actualización de versión y compras

- El código interno de Android se actualiza a `1381`.
- La versión visible dentro de la aplicación se mantiene en `0.0.1`.
- Google Play Billing se actualiza a `8.0.0`, requisito para las funciones de monetización actuales de Google Play.
- Se adapta la lectura del resultado de productos a la API de Billing `8.0.0`.

## Verificación

- La compilación Kotlin/Java release completó con Billing `8.0.0`.
- El AAB local generado para el código `1381` fue validado con R8, Billing `8.0.0` y firma persistente.
- La recompilación final después de mantener `versionName 0.0.1` se interrumpió durante R8 porque el entorno agotó sus recursos; la configuración fuente queda lista para repetirla.
