# Auditoría Coach 1.1.10.632

## Corrección

- La prueba de la build contextual del draft ahora comprueba que `Morgana` esté dentro del detalle expandido, sin exigir que sea el único nodo semántico de la pantalla.
- Se conserva la semántica accesible localizada de la build y se evita que las coincidencias válidas del rival, los objetos y las runas provoquen un falso fallo.

## Archivos modificados

- `app/src/test/java/com/example/DraftChampionSelectionTest.kt`
- `app/build.gradle.kts`
- `docs/coach-audit-1.1.10.632.md`

## Verificación

- `versionCode`: 1348.
- `versionName`: `1.1.10.632`.
- Se ejecutará la validación selectiva de la corrección sobre la rama de corrección antes de la validación completa.
