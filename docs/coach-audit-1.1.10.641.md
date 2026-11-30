# Auditoría de Coach 1.1.10.641

## Inicio seguro de la validación

- El clasificador de validación dirigida reconoce cuando una actualización sustituye la revisión previa y esa referencia ya no está disponible durante la descarga del código.
- En lugar de detenerse antes de ejecutar pruebas, ese caso pasa de forma conservadora a validación completa.
- Se añadió una prueba de regresión para la referencia previa ausente.

## Verificaciones

- La prueba unitaria del clasificador cubre la recuperación de una comparación Git no disponible.
- La validación completa se iniciará desde esta revisión, porque incluye infraestructura compartida.
