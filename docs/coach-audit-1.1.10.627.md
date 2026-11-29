# Coach 1.1.10.627 (1343)

La build contextual del draft deja de mostrarse como texto plano. Cada campeón seleccionado en aliados o rivales tiene una etiqueta visual animada con su avatar, objetos y runas del catálogo local; al tocarla se abre una ventana con objetos principales, botas, opciones situacionales, runas, hechizos, rivales considerados y motivos del ajuste.

La etiqueta se actualiza mientras avanza el draft y calcula cada campeón desde su propio rol y perspectiva: para los aliados usa la composición rival como amenaza y para los rivales invierte los equipos. Se conservan las reglas de build existentes, incluidos el objeto inicial obligatorio de Soporte y Aplastar para Jungla.

## Archivos y verificaciones

- Componente visual y ventana de build: `DraftBuildAdvice.kt`.
- Tablero de builds vivas en la aplicación y en el overlay: `DraftAnalysisTab.kt` y `FloatingDraftCoachView.kt`.
- Textos localizados: `values/strings.xml`, `values-pt/strings.xml` y `values-pt-rBR/strings.xml`.
- Prueba de interfaz para aliados, rivales y apertura de la ventana: `DraftChampionSelectionTest.kt`.
- `:app:compileDebugKotlin` completado correctamente.
- `:app:testDebugUnitTest --tests com.example.DraftChampionSelectionTest` completado correctamente en español y portugués.
- `:app:testDebugUnitTest --tests com.example.AppReliabilityTest` completado correctamente.
