# Auditoría de Coach 0.0.23 (1421)

## Suscripciones Premium

- Se reforzó la confirmación antes de comprar: muestra la moneda, el costo,
  el saldo posterior y la fecha final estimada.
- El tiempo Premium se acumula sobre el plazo vigente; no reemplaza ni pierde
  los días que aún quedaban.
- El servidor sigue siendo la autoridad: exige el saldo completo y descuenta
  la esencia junto con la activación en una transacción idempotente.
- Una compra nueva no se guarda como reserva ni se envía a la cola. Si falla
  el transporte, se conserva el mismo identificador para reintentar sin
  duplicar el cargo.
- Cuando faltan esencias, los botones llevan directamente al panel de compra
  de la moneda elegida, Azul o Naranja.

## Archivos modificados

- `app/build.gradle.kts`
- `app/src/main/assets/translations_ui_pt.json`
- `app/src/main/java/com/example/data/EconomyRequestPolicy.kt`
- `app/src/main/java/com/example/data/EconomyServiceClient.kt`
- `app/src/main/java/com/example/ui/components/SubscriptionPlansBottomSheet.kt`
- `app/src/test/java/com/example/EconomyRequestPolicyTest.kt`
- `app/src/test/java/com/example/RuntimeVisibilityTest.kt`
- `server/economy/test/emulator.integration.mjs`
- `README.md`
- `docs/economy-operations.md`

## Verificación

- Se añadió una prueba de acumulación de Premium activo.
- Se validó la política de que las compras Premium nuevas no entren en la
  cola de reserva.
- Se actualizaron las comprobaciones de interfaz para redirección a EA/EN y
  se validó el JSON de portugués.
