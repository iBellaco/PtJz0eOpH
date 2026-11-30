# Auditoría de Coach 1.1.10.640

## Build visual del draft

- La ventana de la build se compactó: reduce alto máximo, espaciados, tarjetas e iconos sin quitar la selección táctil ni las imágenes del catálogo.
- Los tres objetos principales continúan intactos y las reglas obligatorias de soporte y jungla se conservan.
- Las respuestas situacionales priorizan primero las opciones publicadas para el campeón y agregan únicamente opciones verificadas del catálogo cuando falta respuesta para un rival confirmado.
- Cada objeto situacional guarda los campeones a los que responde y una explicación concreta de su efecto: anti-curación, reducción de escudos, penetración contra primera línea, supervivencia ante daño físico o mágico, explosión o control.

## Efectos y felicitaciones de temporada

- Los efectos visuales de Navidad y Año Nuevo tienen calendarios propios, independientes de las felicitaciones.
- Por defecto, el efecto navideño cubre del 19 al 26 de diciembre; la felicitación navideña se limita al 25. El efecto de Año Nuevo cubre del 31 de diciembre al 1 de enero y su felicitación se limita al 1 de enero.
- Las cuatro programaciones se controlan por fecha, hora y zona horaria local de cada dispositivo; las configuraciones antiguas conservan su comportamiento hasta guardarse con los nuevos controles separados.

## Verificaciones

- Se añadieron pruebas para la cobertura de todos los rivales, agrupación de respuestas compartidas, explicaciones no vacías, calendarios independientes y compatibilidad con configuraciones previas.
- La auditoría de contenido portugués terminó sin residuos de español en superficies visibles.
- La ejecución local de pruebas Android quedó pendiente porque el entorno no pudo descargar Gradle por una conexión rechazada; la validación selectiva comprobará compilación y pruebas en el entorno de integración.
