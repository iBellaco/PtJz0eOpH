# Auditoría Coach 0.0.2

## Cambio

- Se generó una nueva identidad de firma para distribución directa de Coach,
  porque no están disponibles el keystore ni las credenciales anteriores.
- La compilación de producción ahora recibe el alias y las contraseñas mediante
  variables y secretos, sin incluir credenciales en archivos versionados.
- Las validaciones de prueba mantienen su firma efímera independiente.

## Verificación

- `versionCode`: 1368.
- `versionName`: `0.0.2`.
- Pruebas de preparación y restauración de firma: correctas.
- Pruebas de estructura del flujo de validación: correctas.
- Restauración local del keystore y coincidencia de huella: correctas.

## Pendiente

- Configurar en el proveedor de integración los secretos y la variable de la
  nueva identidad antes de publicar una ejecución.
