# Coach 0.0.1.1374 — posición de baneos y build del overlay

## Cambios

- El perfil activo de Xiaomi `24122RKC7G` usa las coordenadas X/Y guardadas en `docs/xiaomi-24122rkc7g-vision-draft-calibration.md`; no se interpolan ni se uniforman los cinco centros aliados.
- La búsqueda de baneos conserva los centros X y Y de la geometría calibrada del dispositivo. Las filas medidas ya no se buscan únicamente con las muestras verticales genéricas.
- Se mantuvo el envío automático del diagnóstico para cuentas Premium con Auto-Scan activo y se fijó el tiempo en 3 minutos.
- La build del draft permanece dentro de la ventana Compose del overlay para evitar crear una ventana de diálogo incompatible con el servicio flotante.

## Verificación

- Se revisó la geometría Xiaomi `24122RKC7G` para la captura `1280x576`.
- `git diff --check` sin errores.
- La validación Android queda a cargo del flujo publicado porque la descarga local de Gradle fue rechazada por el entorno.
