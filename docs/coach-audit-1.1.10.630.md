# Auditoría de Coach 1.1.10.630

- `versionCode`: 1346
- `versionName`: 1.1.10.630

## Corrección incluida

- La pantalla de draft muestra una sola entrada de Build del draft, únicamente para el campeón confirmado del jugador.
- La entrada cerrada es textual y compacta: no repite el avatar ni muestra iconos de objetos. Al expandirla, detalla objetos, botas, runas y hechizos.
- Los ajustes situacionales solo se muestran cuando una selección confirmada los activa y cada uno indica los campeones rivales o aliados que lo motivaron.
- Las botas y la runa adaptativa también conservan sus objetivos concretos, para que un cambio de campeón en el draft sea visible aunque la categoría de respuesta se mantenga.
- Se retiraron las builds visibles de campeones alternativos, aliados y rivales; las recomendaciones conservan su análisis sin duplicar builds ajenas.
- La clave de recálculo se forma con campeón, línea, aliados, rivales y oponente de línea actuales, incluso si el overlay actualiza sus listas en el mismo objeto.

## Archivos modificados

- `app/src/main/java/com/example/data/DraftBuildPolicy.kt`
- `app/src/main/java/com/example/model/Champion.kt`
- `app/src/main/java/com/example/ui/components/DraftBuildAdvice.kt`
- `app/src/main/java/com/example/ui/screens/DraftAnalysisTab.kt`
- `app/src/main/java/com/example/service/FloatingDraftCoachView.kt`
- Recursos en español y portugués.
- Pruebas de política y composición del draft.

## Verificación

- Se añadieron regresiones para diferenciar una respuesta contra curación de una respuesta contra escudos, con el campeón detonante incluido en cada resultado.
- Se actualizó la prueba de interfaz para confirmar la expansión textual, el recálculo al cambiar rivales y la ausencia de tarjetas para campeones ajenos.
- La compilación local no pudo iniciarse porque el entorno no dispone de la distribución de Gradle y rechazó su descarga; la validación automatizada comprobará compilación y pruebas antes de la entrega.
