# Auditoría Coach 0.0.1.1374

## Ajuste de flujos

- `main` queda dedicado a entregar el APK y el ZIP a partir de una validación completa ya aprobada.
- Si `main` no encuentra un artefacto validado con el mismo contenido, termina con un error claro y no repite la validación.
- La publicación de reglas y el servicio de cuentas ya no se ejecutan automáticamente con cada cambio de `main`; conservan la revisión por solicitud y la ejecución manual o programada que corresponde a cada servicio.

## Archivos modificados

- `.github/workflows/build-apk.yml`
- `.github/workflows/firestore-rules.yml`
- `.github/workflows/account-deletion.yml`
- `app/build.gradle.kts`

## Verificación

- `versionCode`: 1374.
- `versionName`: `0.0.1.1374`.
- La validación selectiva de esta corrección debe ejecutarse en `fix-error` antes de pasar a `coach-validacion`.
