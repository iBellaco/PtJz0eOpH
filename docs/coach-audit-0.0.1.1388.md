# Auditoría Coach 0.0.1 · código 1388

## Corrección de validación

- La ejecución anterior compiló los dos APK release y aprobó las pruebas dirigidas del escáner. Una única prueba de regresión conservaba la coordenada inicial antigua para el hueco aliado Xiaomi y falló.
- La prueba ahora exige la posición nueva del hueco aliado, distingue el centro del retrato seleccionado y comprueba que el puesto rival permanece en la columna fija.

## Estado

- El cambio visual del perfil Xiaomi se conserva. La validación automatizada debe repetirse con esta expectativa actualizada.
- La alineación sobre el Xiaomi físico todavía requiere comprobación con Auto-Scan activo.
