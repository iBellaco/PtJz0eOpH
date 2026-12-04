# Auditoría Coach 0.0.1.1373

## Corrección

- La publicación de reglas que permiten responder y cerrar conversaciones de soporte ahora es obligatoria en el flujo de permisos.
- Si la cuenta de publicación no puede aplicar esas reglas, el flujo termina con error visible en vez de reportar una publicación aparentemente correcta.

## Archivos modificados

- `.github/workflows/firestore-rules.yml`
- `app/build.gradle.kts`

## Verificación

- `versionCode`: 1373.
- `versionName`: `0.0.1.1373`.
- La publicación remota queda pendiente de la ejecución del flujo en `main`; no se monitoreará continuamente.
