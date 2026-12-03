# Auditoría de Coach 0.0.1.1372

## Corrección

- Los moderadores pueden responder tickets visibles de soporte y cerrar la conversación.
- Se conservaron la auditoría obligatoria, la exclusión de tickets administrativos y la transición irreversible de estados procesados.
- Los eventos de auditoría aceptan únicamente `previousValue` y `detail` como metadatos acotados adicionales.

## Verificaciones

- Prueba de sintaxis JavaScript de la suite de reglas: correcta.
- `git diff --check`: correcto.
- Se añadió una prueba de reglas para respuesta y cierre por moderador con metadatos de auditoría.
