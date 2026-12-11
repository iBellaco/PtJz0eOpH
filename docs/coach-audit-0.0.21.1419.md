# Auditoría de Coach 0.0.21 (1419)

## Cierre fiable del overlay

- El botón «Detener Asistente» ahora tiene un área táctil mínima de 48 dp y una
  etiqueta de prueba accesible.
- El botón, la acción de la notificación y el gesto de arrastrar la burbuja al
  objetivo inferior comparten una única rutina de apagado.
- El apagado retira de inmediato las ventanas del overlay, cancela la captura,
  detiene el escáner, elimina la notificación foreground y evita que el servicio
  conserve una proyección activa.
- El gesto de cierre ya no depende de que la ventana del objetivo inferior haya
  terminado de medirse; usa una geometría de respaldo y tolera la actualización
  final de WindowManager después de soltar.

## Verificación

- Pruebas dirigidas de la geometría de cierre con objetivo medido y sin medir.
- Prueba Compose del botón de detención.
- `git diff --check`.
- La ejecución anterior de validación completa quedó roja por límites
  temporales de Maven/Robolectric; esta revisión se publica en `fix-error` para
  ejecutar una única validación selectiva antes de volver a `coach-validacion`.
