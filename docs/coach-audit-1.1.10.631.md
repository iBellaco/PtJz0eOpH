# Auditoría de Coach 1.1.10.631

- `versionCode`: 1347
- `versionName`: 1.1.10.631

## Corrección incluida

- Se corrigió la construcción de la descripción accesible de la entrada Build del draft.
- El texto localizado se resuelve antes de crear la semántica de la interfaz, por lo que la vista vuelve a compilar en modo de depuración y de entrega.
- La corrección no modifica el cálculo de objetos, botas o runas: conserva la build textual adaptada al draft de la versión anterior.

## Verificación

- El fallo se reprodujo y se aisló en la compilación de Kotlin de `DraftBuildAdvice.kt`.
- Los recursos en español y portugués se volvieron a validar localmente; la compilación completa queda cubierta por la siguiente validación dirigida.
