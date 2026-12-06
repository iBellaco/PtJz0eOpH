# Coach 0.0.1 (1397): publicación del APK validado sin AAB en GitHub

## Problema

La entrega de `main` fallaba al exigir una firma persistente almacenada como secreto. El propietario prepara el AAB localmente y autorizó retirar esa exigencia del flujo de GitHub.

## Cambios

- `.github/workflows/build-apk.yml` ya no consulta el secreto de firma en `main` ni compila o publica un AAB.
- `main` reutiliza el APK de la validación completa y verifica su certificado real contra la procedencia del mismo artefacto, además de su hash, versión y prueba de ofuscación.
- El lanzamiento de GitHub contiene únicamente el APK validado y el ZIP del código fuente.
- `.github/scripts/verify-apk-signing.py`, `.github/scripts/test_parallel_validation.py` y `AGENTS.md` reflejan esta modalidad de entrega.
- `app/build.gradle.kts` incrementa el código de versión a 1397.

## Verificaciones

- Ejecutar pruebas de estructura del flujo, procedencia, firma y ofuscación.
- La validación completa en `coach-validacion` debe pasar antes de fusionar.
- La firma temporal del APK de GitHub puede impedir actualizar directamente una instalación anterior. El AAB para Google Play se prepara localmente con la firma correspondiente.
