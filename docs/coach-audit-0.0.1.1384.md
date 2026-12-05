# Auditoría Coach 0.0.1 · código 1384

## Corrección

- Se acotan los campos que puede cambiar una respuesta o cierre de soporte por moderación. El registro de auditoría ya no autoriza cambios ajenos al ticket, y el estado completado debe concordar con el estado final.
- Las respuestas requieren identificador y texto con límites explícitos.
- La aplicación escribe solo los campos permitidos en el ticket principal cuando responde un moderador.

## Archivos

- `firestore.rules`
- `app/src/main/java/com/example/data/SupportReplyManager.kt`
- `tests/firestore/rules.test.mjs`
- `app/build.gradle.kts`

## Verificación

- Prueba dirigida de respuestas, cierres y rechazo de cambios ajenos al ticket.

## Pendiente

- Publicar las reglas corregidas y probar la respuesta y el cierre con cuentas reales.
