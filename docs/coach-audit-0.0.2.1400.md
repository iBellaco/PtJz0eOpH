# Auditoría de Coach 0.0.2 (1400)

## Corrección aplicada

- Las evidencias de calibración conservan el ancho y alto exactos del fotograma original.
- Se eliminó el redimensionamiento interno a 1280 px de la copia de evidencia del escáner.
- El mensaje de diagnóstico incluye las dimensiones reales de sus tres capturas.
- El límite de bytes se mantiene reduciendo únicamente la calidad JPEG cuando es necesario; nunca se cambia la resolución.
- Las coordenadas de Sofía no se modifican hasta recibir su confirmación del tamaño del dispositivo.

## Verificación

- Se añadieron pruebas para capturas pequeñas y grandes que comprueban las dimensiones del resultado codificado y decodificado.
- Se ejecutará la prueba unitaria dirigida de evidencia de calibración antes del push.
