# Auditoría de Coach 0.0.14 (1412)

## Suscripciones Premium pendientes

- Se añadió un bloqueo server-side por usuario en
  `premium_subscription_locks/{uid}`. La cuenta solo puede tener una
  solicitud Premium activa en estado `PENDING`, `PROCESSING` o `REVIEW`.
- El bloqueo se crea junto con la reserva de esencias y la solicitud de
  soporte dentro de la misma transacción.
- Un reintento con un identificador nuevo reutiliza la solicitud existente y
  devuelve su `operationId`; no vuelve a descontar esencias ni crea otro
  mensaje, ticket o mes Premium.
- La validación del bloqueo ocurre antes de calcular el precio y el saldo, por
  lo que un reintento no puede convertir la reserva anterior en una segunda
  compra.
- La resolución administrativa actualiza el bloqueo a `APPROVED` o
  `REJECTED` y conserva la idempotencia de aprobación y reembolso. Una
  solicitud antigua no puede resolver una solicitud distinta que ya esté activa.

## Interfaz

- Después de enviar una solicitud, el diálogo deshabilita los planes mientras
  la decisión del administrador está pendiente y muestra que las esencias ya
  fueron reservadas.

## Verificación

- `npm test` en `server/economy`: 54/54 pruebas correctas.
- Integración con emuladores de Firestore y Auth: 32/32 casos correctos.
- Se verificó la concurrencia: dos compras simultáneas dejan una sola reserva,
  una sola solicitud pendiente y un único descuento.
- `node --check server/economy/service.mjs`
- `node --check server/economy/test/emulator.integration.mjs`
- `git diff --check`
