# Auditoría Coach 0.0.1 · código 1394

## Corrección de geometría

- La validación 1393 detectó una regresión de 6 px y 12 px en dos capturas nativas.
- Se restauraron las coordenadas predeterminadas y los perfiles no relacionados con los dispositivos reportados.
- La simetría y la reparación de perfiles guardados quedan limitadas a Sofia (nubia NX809J) y Criss (Samsung SM-S938B), sin cambiar las demás calibraciones.

## Verificación

- Las suites de economía y la compilación del APK pasaron en 1393.
- La nueva validación debe confirmar la regresión corregida en la suite de geometría.
