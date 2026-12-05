# Auditoría Coach 0.0.1 · código 1390

## Restauración de producción

- Se restauró el almacenamiento privado de la identidad de firma en un release borrador que no se publica.
- La configuración Android entregada por el propietario se guarda dentro del mismo almacenamiento privado y se restaura durante la compilación de `main` sin versionar archivos locales.
- La validación de ramas conserva la firma temporal y la configuración local de prueba.
- Los releases públicos anteriores permanecen eliminados.

## Verificación

- La huella del certificado del `.jks` coincide con la registrada en el manifiesto de firma.
- Se añadió una prueba para restaurar la configuración Android desde el almacenamiento privado.
