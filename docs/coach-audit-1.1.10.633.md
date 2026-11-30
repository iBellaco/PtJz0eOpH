# Auditoría Coach 1.1.10.633

## Cambios

- La build del draft abre una ventana visual con los recursos del catálogo. Sus tres objetos principales, los objetos situacionales, botas, runas y hechizos son pulsables y muestran su descripción junto con los campeones confirmados que explican la elección.
- La recomendación conserva el contexto del campeón y la línea seleccionados: no rellena huecos con objetos genéricos. El editor exige tres objetos principales, el objeto de misión obligatorio para soporte y Aplastar para Jungla; la build de draft coloca Aplastar primero.
- Los efectos de Navidad y Año Nuevo tienen saludos, estilos visuales y programación distintos. Se activan para todos de forma predeterminada el 25 de diciembre y el 1 de enero, y se configuran por fecha, hora y minuto local de cada dispositivo.
- Las acciones de calibración y diagnóstico de la superposición se muestran únicamente con acceso Premium.
- Se completaron las traducciones portuguesas para las nuevas etiquetas, motivos y felicitaciones.

## Archivos principales

- app/src/main/java/com/example/ui/components/DraftBuildAdvice.kt
- app/src/main/java/com/example/data/DraftBuildPolicy.kt
- app/src/main/java/com/example/ui/components/ChampionBuildCreatorDialog.kt
- app/src/main/java/com/example/data/SeasonalEffectsManager.kt
- app/src/main/java/com/example/ui/components/SeasonalEffectsAdminCard.kt
- app/src/main/java/com/example/ui/components/SeasonalEffectsLayer.kt
- app/src/main/java/com/example/service/FloatingOverlayContent.kt

## Verificación

- versionCode: 1349.
- versionName: 1.1.10.633.
- Comprobación de diferencias y sintaxis JSON completada localmente.
- La ejecución local de Gradle no pudo iniciarse porque el entorno rechazó la conexión a la distribución de Gradle. Se solicitará validación dirigida de la compilación y las pruebas afectadas.
