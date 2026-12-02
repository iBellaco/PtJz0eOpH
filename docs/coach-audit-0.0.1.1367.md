# Auditoría de Coach 0.0.1 — build 1367

Fecha: 2026-12-02

## Cambios implementados

- Las tarjetas de campeones muestran el indicador de subida o bajada de categoría en una esquina, evitando que el contenido variable rompa la simetría.
- El nombre de cada campeón usa el color de su tier y las tasas Pick y Ban se muestran con colores diferenciados.
- El selector visible de la clasificación queda limitado a Global y China; Global permanece como selección predeterminada. La sincronización interna conserva la actualización de las fuentes EU, NA y SEA.
- El onboarding de cuatro tarjetas identifica de forma consistente la clasificación Global y China en español y portugués.
- El panel de usuario conserva las superficies de streamer y patrocinador únicamente para sus roles correspondientes; una cuenta administradora no las muestra en Coach.

## Versión

- `versionName`: `0.0.1`
- `versionCode`: `1367`

## Archivos principales

- `app/build.gradle.kts`
- `app/src/main/java/com/example/data/sync/MetaRegion.kt`
- `app/src/main/java/com/example/data/sync/GlobalMetaSyncService.kt`
- `app/src/main/java/com/example/model/RolePanelAccess.kt`
- `app/src/main/java/com/example/ui/auth/AuthScreen.kt`
- `app/src/main/java/com/example/ui/components/ChampionRateLine.kt`
- `app/src/main/java/com/example/ui/components/TierMovementBadge.kt`
- `app/src/main/java/com/example/ui/screens/TierListTab.kt`
- `app/src/main/res/values/startup_information.xml`
- `app/src/main/res/values-pt/startup_information.xml`
- `app/src/test/java/com/example/AppReliabilityTest.kt`
- `app/src/test/java/com/example/LocalizationSurfaceTest.kt`
- `app/src/test/java/com/example/MetaRegionRegressionTest.kt`
- `app/src/test/java/com/example/RuntimeBehaviorTest.kt`

## Verificaciones

- `git diff --check` sin errores.
- Pruebas unitarias dirigidas para clasificación regional, migración del selector, presentación de roles y superficies de acceso.
- La compilación y la APK de producción quedan para la validación oficial con Android SDK y firma configurados.
