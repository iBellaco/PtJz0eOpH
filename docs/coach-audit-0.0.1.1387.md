# Auditoría Coach 0.0.1 · código 1387

## Cambio

- El perfil Xiaomi 24122RKC7G usa las dos filas de baneos simétricas medidas en la captura de 1280×576: cinco centros aliados y cinco rivales separados 46 px, todos a Y=30 px.
- Se distingue el centro del hueco aliado vacío del retrato seleccionado para que cada fila pueda desplazarse por separado. La estabilización conserva la columna del retrato seleccionado.
- La columna de los cinco puestos rivales se fija a la posición observada durante la selección. Un cambio de retrato o un anillo falso no mueve sus cajas. El perfil se reinicia cuando cambian dimensiones, viewport o calibración.
- Una calibración guardada que sea idéntica al perfil Xiaomi antiguo se migra al nuevo. Las calibraciones manuales distintas permanecen intactas.

## Verificación

- Pruebas dirigidas para las coordenadas y alias del Xiaomi, la migración, la distinción entre las dos posiciones aliadas y el bloqueo de la columna rival.
- La compilación y las pruebas automáticas se ejecutan mediante una única validación tras publicar el cambio. Queda pendiente comprobar la alineación sobre el teléfono físico con Auto-Scan activo.
