# Auditoría Coach 0.0.1 · código 1382

## Corrección de compras de Esencia

- Se vuelve a consultar en Google Play el producto seleccionado antes de iniciar el pago, y se hace una consulta individual si la consulta del catálogo no lo devolvió.
- El flujo de compra incluye el token de la opción de compra activa de Billing 8.
- Los precios del catálogo se muestran con el formato y la moneda que informa Google Play.
- La versión visible permanece en `0.0.1`; el código interno pasa a `1382`.

## Verificación

- La compilación Kotlin de release terminó correctamente.
- `git diff --check` sin errores.
- No se generó ni entregó un APK o AAB.
- Queda pendiente validar la compra desde una instalación de prueba distribuida por Google Play.
