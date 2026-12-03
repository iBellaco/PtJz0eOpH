# Auditoría Coach 0.0.1 (1369)

## Corrección aplicada

- Se corrigió la restauración de la identidad persistente desde el borrador
  privado para recuperar también el alias y las credenciales del mismo
  keystore.
- Las credenciales restauradas se pasan a los pasos posteriores del flujo sin
  imprimirse ni incorporarse al repositorio.
- Se conserva la huella pública de la nueva identidad y se mantiene la
  protección contra claves efímeras para la publicación.

## Versión

- `versionCode`: 1369, conservado para respetar la progresión de Android.
- `versionName`: `0.0.1`.

## Verificación prevista

- Pruebas Python de restauración y política de firma.
- Validación de estructura y contenido del flujo.
- El flujo publicado debe confirmar la restauración de la identidad y volver a
  generar el APK firmado antes de entregar artefactos.
