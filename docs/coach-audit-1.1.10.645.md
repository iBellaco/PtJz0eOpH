# Auditoría Coach 1.1.10.645

## Alcance

- Corrige el mensaje de validación del uso diario para resolverlo durante la
  composición de la pantalla y reutilizarlo al pulsar Guardar. Así, el guardado
  de los contadores de coordenadas y diagnósticos compila en las variantes de
  publicación.
- Conserva la gestión independiente de límite y enviados hoy de ambos canales
  de evidencia por cuenta.

## Validación realizada

- Las comprobaciones previas de catálogos, idiomas y planes de prueba terminaron
  correctamente en la validación remota.
- `git diff --check`
- `python3 .github/scripts/validate-localized-resources.py`
- `python3 .github/scripts/validate-patch-content.py`
- `python3 tools/update-champion-builds.py --check`
- `bash tools/audit-portuguese.sh`

## Validación pendiente

La compilación remota señaló la llamada de idioma fuera del contexto visual;
esta versión la corrige y debe completar de nuevo la compilación de publicación.
