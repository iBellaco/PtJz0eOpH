# Auditoría de Coach 0.0.5 (1403)

## Corrección del flujo rojo

- Se añadió la traducción portuguesa brasileña de `draft_waiting_ally_side`, que faltaba en `values-pt-rBR/strings.xml`.
- La validación anterior se detuvo en las comprobaciones previas de recursos localizados; no fue un fallo del escáner ni de la recuperación del lado aliado.
- Se conserva la recuperación OCR del lado aliado, la regla de seguir escaneando cuando solo hay rivales, el restablecimiento de Premium al cerrar sesión y las capturas de coordenadas sin redimensionamiento.

## Verificación

- Se ejecutó la comprobación de recursos localizados después de añadir la cadena faltante.
- Se incrementó la versión a 0.0.5 (1403) para esta corrección.
