# Auditoría Coach 0.0.1.1371 (1371)

## Correcciones implementadas

- La clasificación distribuye cada categoría en filas de cinco tarjetas y
  aprovecha el ancho disponible para evitar huecos visuales innecesarios.
- La bandera del idioma de cada reporte queda anclada en la esquina superior.
- Los roles del usuario se presentan en orden explícito: rol principal y luego
  rol secundario, cada uno en su propia línea.
- Las respuestas de soporte actualizan primero la conversación compartida; el
  espejo de la bandeja se sincroniza por separado para que una restricción de
  datos antiguos no bloquee a los moderadores.
- Los cambios de estado actualizan primero la fuente compartida y el panel solo
  refleja el nuevo estado después de confirmarse la escritura.
- Se retiró el cambio manual a Leído y el estado pasa automáticamente a Leído
  cuando responde un moderador o administrador.
- Un mensaje que ya salió de Pendiente no puede volver a Pendiente.

## Versión

- `versionCode`: 1371.
- `versionName`: `0.0.1.1371`.

## Verificación

- `git diff --check`.
- Prueba unitaria de transición irreversible de estados.
- Compilación y pruebas Android pendientes de ejecución local.
