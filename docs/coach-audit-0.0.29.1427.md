# Compra Premium con esencias mediante Cloudflare · 0.0.29 (1427)

## Incidente y corrección

La versión 1426 dirigía la confirmación a la función de Firebase `coachEconomy` que devolvía HTTP 404. El Worker `coach-economy` aún respondía con la plantilla inicial. El saldo mostrado en pantalla era una estimación local.

Android 1427 envía la compra directamente al Worker por HTTPS con token de Firebase. La operación se identifica por cuenta, plan y moneda. Android conserva el ID ante fallos de transporte y ante cambios de idioma. Solo muestra éxito si recibe la aprobación del usuario y la operación esperados. Un saldo insuficiente abre la tienda de la moneda correspondiente.

El Worker valida la sesión, la cuenta, las solicitudes antiguas pendientes, el precio del plan y el saldo. La transacción actualiza la moneda elegida y el vencimiento, además de crear el recibo, el historial y las notificaciones. Se conserva el tiempo pagado vigente. El procesamiento de compras nuevas es independiente de las tareas programadas. Se mantienen las reglas y el modelo de acceso temporal por `premiumUntil`.

## Pruebas y estado

- Validaciones de versión y recursos localizados superadas.
- 58 pruebas del servicio superadas con Firestore local. Se simuló la identidad de Google y la pérdida de una respuesta tras confirmar la transacción. Dos reintentos simultáneos descontaron 100 EA una vez. Dos pedidos distintos con saldo para uno produjeron una única aprobación. Se comprobó también el cobro de 9 EN, la extensión, el bloqueo por eliminación o suspensión y el rechazo por saldo insuficiente.
- Compilación de depuración correcta y ocho pruebas de `EconomyRequestPolicyTest` superadas con Kotlin y JUnit, también ejecutadas con `./gradlew :app:testDebugUnitTest --tests com.example.EconomyRequestPolicyTest --no-daemon --max-workers=2`.
- Worker publicado. `GET /health` devolvió HTTP 200 con `configured=false` y la compra sin sesión devolvió HTTP 401. Falta configurar `FIREBASE_SERVICE_ACCOUNT` según `docs/economy-operations.md` y verificar con una cuenta de prueba antes de distribuir la aplicación. No se realizaron cargos reales.

## Archivos

- `app/build.gradle.kts`
- `app/src/main/assets/translations_ui_pt.json`
- `app/src/main/java/com/example/data/AccountOperationIds.kt`
- `app/src/main/java/com/example/data/EconomyRequestPolicy.kt`
- `app/src/main/java/com/example/data/EconomyServiceClient.kt`
- `app/src/main/java/com/example/data/PendingOperationIds.kt`
- `app/src/main/java/com/example/ui/components/SubscriptionPlansBottomSheet.kt`
- `app/src/test/java/com/example/EconomyRequestPolicyTest.kt`
- `server/economy/cloudflare.mjs`
- `server/economy/test/cloudflare.test.mjs`
- `docs/economy-operations.md`
- `docs/coach-audit-0.0.29.1427.md`
