# Auditoría de Coach 0.0.22 (1420)

## Compra Premium automática

- La compra Premium ahora valida en servidor la cuenta, el plan, la moneda y
  el saldo disponible.
- El descuento de Esencia Azul o Naranja y la extensión del tiempo Premium se
  guardan en una sola transacción; no se requiere aprobación manual.
- El identificador de operación, el bloqueo por cuenta y el comprobante hacen
  que un reintento o una interrupción de transporte no genere un segundo
  cargo.
- Las solicitudes antiguas que aún estaban pendientes se migran
  automáticamente al nuevo flujo. Si el saldo ya no alcanza, se rechazan sin
  dejar saldo negativo.
- Se registra una confirmación privada para administración y una notificación
  normal en la bandeja del usuario, sin mostrar su correo a otros usuarios.

## Interfaz y textos

- La pantalla de planes informa que la comprobación, el cargo y la activación
  son automáticos.
- Se actualizaron los mensajes de recuperación y las traducciones de
  portugués para no mencionar una aprobación administrativa inexistente.

## Archivos modificados

- `app/build.gradle.kts`
- `app/src/main/assets/translations_ui_pt.json`
- `app/src/main/java/com/example/data/EconomyServiceClient.kt`
- `app/src/main/java/com/example/ui/components/SubscriptionPlansBottomSheet.kt`
- `server/economy/index.mjs`
- `server/economy/maintenance.mjs`
- `server/economy/service.mjs`
- `server/economy/test/emulator.integration.mjs`
- `README.md`
- `docs/economy-operations.md`

## Verificación

- `node --check` en el servicio, la recuperación, el índice y la integración.
- `npm test --prefix server/economy`: 54 pruebas unitarias correctas.
- Integración con emuladores aislados: 35 casos correctos.
- JSON de traducciones validado y `git diff --check` correcto.
