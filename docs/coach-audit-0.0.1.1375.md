# Auditoría Coach 0.0.1.1375

## Integración de Rek'Sai

- Se añadió Rek'Sai al catálogo de campeones con Jungla como rol principal y Línea de Barón como rol flexible.
- Se incorporaron sus cinco habilidades y sus nombres/descripciones en español y portugués a partir de la página oficial de Wild Rift: https://wildrift.leagueoflegends.com/es-mx/champions/reksai/.
- Se añadió el retrato local, su avatar seleccionable y la resolución de nombres para capturas OCR.
- Se generaron sus dos builds oficiales con asesoría bilingüe, relaciones de enfrentamiento y opciones del catálogo local.
- La aplicación administrativa no forma parte de este cambio.

## Archivos modificados

- `app/build.gradle.kts`
- `app/src/main/res/raw/champions_part2.json`
- `app/src/main/assets/champions_creator_builds.json`
- `app/src/main/assets/habilidades.json`
- `app/src/main/assets/translations_pt.json`
- `app/src/main/assets/champions/reksai.png`
- `app/src/main/java/com/example/data/AvatarCatalog.kt`
- `app/src/main/java/com/example/service/screen/ChampionNameResolver.kt`
- `tools/champion_coaching_profiles.tsv`
- `tools/champion_coaching_mnemonics.tsv`
- `tools/update-champion-builds.py`

## Verificación

- `versionCode`: 1375.
- `versionName`: `0.0.1.1375`.
- Catálogo: 144 campeones y 304 builds por rol.
- La validación selectiva debe ejecutarse en `fix-error` antes de pasar a `coach-validacion`.
