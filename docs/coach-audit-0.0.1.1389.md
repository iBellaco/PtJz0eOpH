# Auditoría Coach 0.0.1 · código 1389

## Corrección de validación

- La validación completa dejó de depender del borrador privado usado como almacén de firma.
- Las ejecuciones de `coach-validacion` preparan una firma efímera para sus APK de prueba y no crean ni publican releases.
- `main` conserva la exigencia de la firma persistente para cualquier entrega de producción.

## Estado

- Se mantienen eliminados todos los releases existentes.
- La validación completa debe repetirse después de publicar esta corrección.
