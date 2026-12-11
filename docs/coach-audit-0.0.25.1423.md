# Auditoría de Coach 0.0.25 (1423)

## Prueba de compra de esencias insuficientes

- La prueba ahora desplaza cada botón de compra de esencias al área visible,
  verifica que esté visible, lo pulsa y espera a que Compose procese la acción.
- El flujo de producción ya mantenía habilitados estos botones y enviaba a la
  tienda de la moneda correspondiente; el rojo provenía de la prueba que no
  materializaba correctamente la interacción antes de comprobar el callback.

## Verificación

- El fallo de referencia en `RuntimeVisibilityTest` era
  `expected: BUY:BLUE, actual: vacío`, también observado en el trabajo de
  auditoría renderizada.
- Pendiente de repetir el flujo selectivo de `fix-error` con esta interacción.
