# Coach 0.0.1 (1395): restauración de firma persistente

## Problema

El lanzamiento privado que guarda la firma de publicación fue eliminado. Su identificador anterior quedó en `.github/coach-signing.json`, por lo que la validación de `main` no pudo acceder a la identidad de firma.

## Cambios

- Se creó de nuevo el borrador privado con la misma clave y configuración Android proporcionadas por el propietario.
- Se actualizó `.github/coach-signing.json` con el identificador nuevo del borrador privado.
- Se incrementó `versionCode` a 1395 en `app/build.gradle.kts` para identificar la siguiente entrega.

## Verificaciones

- El certificado del archivo JKS coincide con la huella esperada del proyecto.
- El borrador se mantiene privado y su contenido satisface el contrato de restauración.
- La validación selectiva y la compilación oficial quedan sujetas a sus ejecuciones en GitHub Actions.
