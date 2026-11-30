# Auditoría de Coach 1.1.10.639

## Estabilidad de la validación completa

- La suite Android completa conserva el fallo inmediato para errores reales de pruebas.
- Si Maven responde explícitamente con el límite temporal HTTP 429 al obtener Robolectric, la suite espera brevemente y repite una sola vez la misma ejecución.
- Cualquier segundo fallo, o cualquier otro error del primer intento, mantiene la validación en rojo.
- El guardián del flujo comprueba que la suite siga sin filtros y que el reintento esté restringido al 429.

## Validación pendiente

- Se ejecutará primero la validación selectiva y, tras quedar verde, la comprobación completa.
