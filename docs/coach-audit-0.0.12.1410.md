# Auditoría de Coach 0.0.12 (1410)

## Actualización de catálogo al parche 7.3h

- Se alineó el parche canónico de la aplicación con `7.3h`, usando las notas oficiales de Wild Rift como fuente.
- Se actualizó Hoja del rey arruinado: el daño contra campeones cuerpo a cuerpo pasa de 8% a 9% de la vida actual.
- Se actualizó Cenizas predestinadas: el precio pasa de 900 a 800 de oro y el poder de habilidad de 40 a 30.
- Se añadió Teleportación al catálogo de hechizos con enfriamiento de 180 s y su descripción en español y portugués.
- Se revisaron las builds de los campeones afectados. No se cambiaron objetos, runas ni hechizos recomendados porque las builds existentes siguen siendo compatibles con los ajustes oficiales; Hoja del rey arruinado ya está contemplada donde aporta valor.
- Las notas oficiales de 7.3h no incluyen cambios de runas, por lo que se conservaron sus valores.
- Se actualizaron las recomendaciones tácticas de Hwei, Lulu, Nasus, Nocturne y Yunara que todavía describían ajustes del parche anterior.

## Archivos modificados

- `app/build.gradle.kts`
- `app/src/main/java/com/example/data/GamePatch.kt`
- `app/src/main/java/com/example/data/WildRiftItemsData.kt`
- `app/src/main/java/com/example/data/WildRiftComponentItemsData.kt`
- `app/src/main/java/com/example/data/WildRiftSpellsAndRunes.kt`
- `app/src/main/assets/wild_rift_component_items.json`
- `app/src/main/assets/hechizos.json`
- `app/src/main/assets/translations_pt.json`
- `src/data/spells.json`
- `app/src/main/res/raw/champions_part1.json`
- `app/src/main/res/raw/champions_part2.json`
- `src/data/champions.json`
- `app/src/test/java/com/example/Patch73fCatalogTest.kt`

## Verificación

- Se regeneró `WildRiftComponentItemsData.kt` desde el JSON fuente mediante `tools/generate-component-items.py`.
- Se validó el JSON de catálogo, hechizos y campeones.
- Se ejecutó `git diff --check` sin errores.
- Se añadieron comprobaciones dirigidas para 7.3h, ambos objetos y Teleportación.
- Se ejecutaron las pruebas unitarias dirigidas de catálogo, balance y formato portugués con resultado exitoso.
- Se compiló el APK release con JDK 21 y la firma persistente adjunta; `apksigner` confirmó las firmas V2 y V3.
- APK release: `com.wrcoach`, versión `0.0.12` (código `1410`), 39.581.394 bytes; SHA-256 del archivo: `c6bbd1d84378f6fca1d76ee16781449b158b69cd9e859d260d1661b28eea7677`.
