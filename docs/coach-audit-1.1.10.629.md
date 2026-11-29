# Auditoría de Coach 1.1.10.629

- `versionCode`: 1345
- `versionName`: 1.1.10.629

## Corrección incluida

- Las opciones situacionales se reordenan por cada campeón realmente seleccionado en el draft: curación, escudos, primera línea, daño mágico o físico, explosión y control.
- La recomendación conserva los objetos publicados para el campeón y la línea elegidos; ninguna selección agrega un objeto genérico ajeno a su catálogo.
- Las respuestas se validaron contra los identificadores reales del catálogo: anti-curación, penetración contra primera línea y resistencia ante daño mágico se aplican solo cuando ese objeto ya pertenece a la build del campeón.
- Las opciones de soporte ahora también priorizan protección cuando el aliado tirador correspondiente ya está seleccionado, y lo indican con la etiqueta `con`.
- El rival directo puede ajustar botas, runa defensiva y hechizo de invocador cuando el catálogo de esa línea contiene la alternativa válida.

## Verificación

- Se añadieron regresiones para escudos, curación, primera línea, penetración publicada y protección de tirador, comprobando además que cada resultado pertenece al catálogo de la build elegida.
- Se mantienen la compilación del módulo, las pruebas de draft y la auditoría de recursos en español y portugués.
