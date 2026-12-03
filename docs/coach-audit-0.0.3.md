# Auditoría Coach 0.0.3

## Cambios implementados

- La tier list queda limitada a los datasets Global y China. Se retiraron del
  código activo los parsers, fuentes, estados y migraciones de servidores
  regionales anteriores, y se limpian sus cachés locales para que no reaparezcan.
- La bandeja de soporte inicia siempre con la etiqueta Soporte.
- Se añadieron las etiquetas Streamer y Premium para cuentas administradoras.
  Esas solicitudes se marcan como exclusivas de administración y no se
  muestran a usuarios de soporte no administradores.
- Se conservaron los cambios locales de la nueva identidad de firma para la
  distribución directa de Coach.

## Archivos principales

- `app/build.gradle.kts`
- `app/src/main/java/com/example/data/sync/MetaRegion.kt`
- `app/src/main/java/com/example/data/sync/BestBuildWrScraper.kt`
- `app/src/main/java/com/example/data/sync/GlobalTierSourceClient.kt`
- `app/src/main/java/com/example/data/sync/RegionalTierParser.kt`
- `app/src/main/java/com/example/data/SupportConversationPolicy.kt`
- `app/src/main/java/com/example/data/FeedbackRepository.kt`
- `app/src/main/java/com/example/ui/components/FeedbackReportUtilities.kt`
- `app/src/main/java/com/example/ui/components/FeedbackReportCard.kt`
- `app/src/main/java/com/example/ui/components/SupportReportDialog.kt`
- `app/src/test/java/com/example/SupportAndStreamerPolicyTest.kt`

## Verificación

- `git diff --check`: correcto.
- Las búsquedas de código activo no encuentran referencias a las fuentes
  regionales retiradas.
- Las pruebas Python de firma y de estructura de validación quedan conservadas
  para la ejecución del flujo de integración.
- La prueba Gradle local no pudo iniciar porque el entorno no tiene descargada
  la distribución Gradle 9.3.1 y la conexión de descarga fue rechazada; la
  compilación y las pruebas Android quedan para el flujo publicado.

## Versión

- `versionCode`: 1369.
- `versionName`: `0.0.3`.
