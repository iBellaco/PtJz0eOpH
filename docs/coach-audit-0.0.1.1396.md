# Coach 0.0.1 (1396): firma de publicación desde un secreto privado

## Problema

La ejecución de `main` falló al buscar un borrador de lanzamiento eliminado. El borrador recreado no resolvía el problema de permisos y el propietario pidió retirarlo.

## Cambios

- Se eliminó el borrador recreado del repositorio.
- `.github/coach-signing.json` conserva solo la huella pública del certificado; ya no apunta a un lanzamiento.
- `.github/scripts/restore-private-signing.py` y `.github/scripts/restore-google-services.py` leen un único secreto de Actions, `COACH_PRIVATE_BUILD_CONFIG`.
- `.github/workflows/build-apk.yml` pasa ese secreto a los pasos de firma y configuración Android.
- `.github/scripts/cleanup-completed-runs.cjs` deja de reservar un borrador de firma.
- `app/build.gradle.kts` incrementa el código de versión a 1396.

## Verificaciones

- Se preparó localmente el contenido del secreto con los archivos aportados por el propietario, sin añadirlo al repositorio.
- La firma y la configuración Android se restauraron desde ese contenido en un directorio temporal.
- La huella del certificado coincide con la esperada; las pruebas de restauración y limpieza pasaron.
- Para publicar, una cuenta con permisos de administración debe guardar el contenido preparado como secreto de Actions; esta conexión recibió HTTP 403 en esa operación.
