# Auditoría de Coach 0.0.15 (1413)

## Corrección de validación localizada

- Se añadió al catálogo portugués la traducción del aviso de solicitud Premium
  pendiente.
- El cambio evita que la auditoría de textos visibles detecte español en la
  interfaz portuguesa después de la protección contra compras duplicadas.

## Verificación

- `validate-localized-resources.py`: correcto.
- `validate-patch-content.py`: correcto.
- `audit-portuguese.sh`: 1818 literales revisados, cero hallazgos en español.
