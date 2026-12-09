# Auditoría de Coach 0.0.16 (1414)

## Solicitudes de suscripción Premium

- Una compra de Premium ahora crea una solicitud administrativa pendiente; no
  descuenta esencias ni activa Premium al enviarla.
- El precio, la moneda, la duración y los saldos de Esencia Azul/Naranja al
  solicitar quedan registrados para revisión administrativa.
- El identificador de la solicitud es idempotente: los reintentos y los
  toques duplicados reutilizan la misma solicitud y no crean cargos ni tickets
  adicionales.
- La aprobación es el único punto que descuenta la esencia y activa o extiende
  el tiempo Premium. La transacción conserva la protección contra doble cargo.
- Si el saldo cambia durante la revisión y ya no alcanza, la aprobación se
  convierte automáticamente en rechazo, sin saldo negativo ni activación.
- Los rechazos de solicitudes nuevas no generan reembolso porque nunca hubo
  cargo. Las solicitudes antiguas que ya habían cobrado siguen siendo
  compatibles y se reembolsan una sola vez.
- La respuesta final llega a la bandeja del usuario como mensaje general; la
  etiqueta interna `SUSCRIPCION`, el correo y el resumen de saldos quedan
  restringidos al administrador.
- Las solicitudes pendientes caducadas se rechazan sin cargo mediante el
  mantenimiento confiable existente.

## Seguridad y privacidad

- `pending_premium_subscriptions` solo puede leerse con claim administrativo y
  no admite escrituras de clientes.
- El reporte administrativo conserva `tag: SUSCRIPCION`, `adminOnly: true` y
  `userId` para que el panel pueda resolverlo sin exponer datos internos al
  usuario.
- El motivo opcional de aprobación/rechazo está validado y limitado a 1000
  caracteres.

## Verificación

- 54 pruebas unitarias del servicio de economía.
- 34 casos de integración del servidor con Firestore/Auth Emulator.
- 70 escenarios de reglas de Firestore.
- Suites de economía administrativa y revisión de patrocinio aprobadas.
- `git diff --check` y compilación Android de `compileDebugKotlin` y
  `compileDebugJavaWithJavac` aprobadas con JDK 21 completo.
- La suite Android completa no terminó porque Robolectric agotó el espacio
  temporal del entorno; no se observó un fallo de aserción del cambio.
- No se modificó la aplicación administrativa separada ni se generaron APK/AAB
  o ZIP locales en esta intervención.
