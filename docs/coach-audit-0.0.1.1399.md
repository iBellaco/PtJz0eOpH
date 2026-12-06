# Auditoría de Coach 0.0.1 (1399)

## Corrección

- El envío de coordenadas comprueba primero la sesión con correo verificado.
- Una sesión no iniciada o no verificada muestra el aviso de acceso requerido,
  aunque todavía no existan las tres capturas del escáner.
- Se conserva la validación de las tres evidencias para las sesiones autorizadas.

## Verificación

- Prueba dirigida: `CalibrationControlsLayoutTest.sendingWithoutAnInitializedVerifiedSessionDoesNotCrashOrClaimDelivery`.
- Versión de depurado: código `1399`, nombre `0.0.1`.
