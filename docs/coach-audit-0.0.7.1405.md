# Coach 0.0.7 · build 1405

## Corrección de identidad en respuestas

- Las respuestas de soporte ya no muestran correos como nombre visible.
- Los valores heredados con formato «Nombre <correo>» se normalizan a «Nombre».
- La corrección se aplica en el historial, las tarjetas de reportes y la escritura de nuevas respuestas.
- Se conserva el correo únicamente en los campos privados necesarios para entrega o contacto.
- Se añadió una prueba de regresión para el formato heredado.
- Se actualizó la versión a 0.0.7 (código 1405).

## Alcance

Este commit se publica únicamente en la rama de corrección `fix-error`; no modifica `main`.
