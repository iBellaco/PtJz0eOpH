# Auditoría de Coach 0.0.11 (1409)

## Alcance

- Se corrigió la compra de Premium para que sea una reserva atómica de esencias, no una activación inmediata.
- Se bloquean compras duplicadas mientras exista una solicitud pendiente para la cuenta.
- La aprobación administrativa activa Premium; el rechazo devuelve exactamente el importe reservado una sola vez.
- La aplicación escribe avisos pendientes y de resolución en la bandeja de entrada del usuario.
- La ruta de moderación del panel de producción usa el servicio confiable `PREMIUM_RESOLVE`.
- Se añadió una reconciliación para el panel administrativo separado que aún actualice directamente `support_reports`.
- Las solicitudes sin decisión durante siete días se rechazan y reembolsan automáticamente mediante el mantenimiento confiable.

## Privacidad y seguridad

- El cliente nunca escribe saldos, `premiumUntil`, recibos ni decisiones de Premium.
- `pending_premium_subscriptions` solo se puede leer por su propietario o por el administrador; no admite escrituras de clientes.
- La decisión administrativa requiere el claim firmado `admin`; los roles o campos del perfil no lo sustituyen.
- El correo sigue siendo un campo privado del reporte; el texto visible al usuario utiliza su nombre de usuario.

## Verificación prevista

- Pruebas unitarias del servicio de economía y validación del payload `PREMIUM_RESOLVE`.
- Pruebas del emulador para reserva, bloqueo de duplicados, aprobación idempotente y rechazo con reembolso único.
- Pruebas de reglas para lectura privada y escritura prohibida de reservas Premium.
- `git diff --check` y compilación de la aplicación después de validar la lógica.
