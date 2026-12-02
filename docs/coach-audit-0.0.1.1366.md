# Auditoría de Coach 0.0.1 — build 1366

Fecha: 2026-12-02

## Cambios implementados

- La lista de tiers presenta cada sección como un tablero compacto: el borde y el encabezado de cada tier quedan arriba, con un color propio por sección.
- Se añadieron los selectores EU, NA y SEA.
- La sincronización de esos servidores obtiene el tier, la línea y el Win Rate publicados por WrTrueMeta.
- Pick Rate y Ban Rate permanecen sin valor cuando la fuente no los publica; no se calculan ni se muestran como datos inventados.
- La ficha y los filtros de línea aceptan las filas regionales basadas en Win Rate, conservando la validación completa para las fuentes que sí publican las tres tasas.

## Versión

- `versionName`: `0.0.1`
- `versionCode`: `1366`

## Archivos principales

- `README.md`
- `app/build.gradle.kts`
- `app/src/main/java/com/example/data/sync/MetaRegion.kt`
- `app/src/main/java/com/example/data/sync/WrTrueMetaParser.kt`
- `app/src/main/java/com/example/data/sync/RegionalTierParser.kt`
- `app/src/main/java/com/example/data/sync/GlobalTierSourceClient.kt`
- `app/src/main/java/com/example/data/sync/BestBuildWrScraper.kt`
- `app/src/main/java/com/example/data/WildRiftRepository.kt`
- `app/src/main/java/com/example/ui/screens/TierListTab.kt`
- `app/src/main/java/com/example/ui/screens/ChampionDetailSheet.kt`
- `app/src/main/assets/translations_ui_pt.json`
- `app/src/test/java/com/example/GlobalTierScrapingTest.kt`
- `app/src/test/java/com/example/GlobalTierSourceClientTest.kt`

## Verificaciones

- `git diff --check` sin errores.
- Pruebas unitarias añadidas para las tres matrices regionales y para filas con Win Rate únicamente.
- El parser se contrastó con la estructura Next.js publicada por WrTrueMeta y sus arrays EU, NA y SEA.
- La compilación local queda pendiente de un entorno con Android SDK configurado.
