# Auditoría Coach 0.0.6 · build 1404

## Corrección del monitoreo de fuentes

- Se dejó de bloquear el scraping únicamente porque Android todavía no había
  marcado la red como validada; si existe una red activa, la solicitud HTTP de
  la fuente decide el resultado real.
- Una consulta sin red actualiza `lastChecked`, por lo que el panel muestra
  «Sin conexión» y no confunde el intento con «Consulta detenida».
- Los snapshots compartidos de China actualizan también la fila de monitoreo.
- La cobertura se calcula con los IDs canónicos del catálogo, sin duplicar
  campeones por nombres o alias de presentación.
- El panel ya no suma cobertura falsa cuando la fuente falló por conexión o
  HTTP; esos datos se muestran como último estado guardado.

## Archivos modificados

- `app/src/main/java/com/example/data/sync/BestBuildWrScraper.kt`
- `app/src/main/java/com/example/ui/components/MetaMonitoringCard.kt`
- `app/build.gradle.kts`
- `docs/coach-audit-0.0.6.1404.md`

## Verificación

- `git diff --check` sin errores.
- `JAVA_HOME=/workspace/.local-jdk-17 ./gradlew :app:testDebugUnitTest --no-daemon --tests com.example.GlobalTierSourceClientTest --tests com.example.LiveMetaRegressionTest`
- Resultado: pruebas dirigidas correctas.
- `:app:assembleDebug` llegó a compilar Kotlin/Java, pero el empaquetado fue
  bloqueado por el `github.keystore` local: la contraseña de
  `androiddebugkey` no coincide. No se modificó ni se reemplazó ninguna clave.
- Las advertencias de descarga de manifests del SDK no afectaron la compilación
  ni las pruebas dirigidas.
