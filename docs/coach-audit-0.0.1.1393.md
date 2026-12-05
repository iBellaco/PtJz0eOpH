# Auditoría Coach 0.0.1 · código 1393

## Cambios unificados

- Las compras Premium que llegan a la cola durable reintentan la misma operación con el mismo identificador. La ejecución es idempotente y reduce la espera del proceso de respaldo.
- Se alinearon las filas aliadas y rivales y sus diámetros en los perfiles medidos de Sofia (nubia NX809J) y Criss (Samsung SM-S938B). También se corrigen perfiles guardados previamente en esos dispositivos.
- Se regularizaron el espaciado horizontal y la altura de ambos baneos en los perfiles reportados.
- Las demás calibraciones medidas y las capturas ya verificadas conservan sus coordenadas originales.
- Se conserva la protección del borrador privado de firma introducida en 1392.
- `versionCode` sube a 1393; `versionName` permanece en `0.0.1`.

## Verificación

- La revisión de `fix-error` 1392 se canceló a petición del propietario antes de integrar estos cambios.
- La compilación pasó; una regresión de captura detectó cambios colaterales en perfiles no reportados. Se acotará la corrección antes de la siguiente validación.
- La demora de compras puede persistir si el servicio por evento aún no está publicado; el worker programado de respaldo se ejecuta cada cinco minutos.
