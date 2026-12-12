# Corrección de compilación del formulario de soporte · Coach 0.0.28 (1426)

Se eliminó un bloque antiguo de envío que había quedado duplicado en `SupportReportDialog.kt` y causaba errores de sintaxis Kotlin. Los reportes y solicitudes de verificación usan ahora la misma llamada a `FeedbackRepository`; el aviso de éxito conserva el texto propio de cada caso.

Archivos: `app/src/main/java/com/example/ui/components/SupportReportDialog.kt`, `app/build.gradle.kts` y este informe.

Verificación: comprobación previa de versión y diferencias. La compilación local se detuvo antes de Kotlin porque Gradle no pudo descargar dependencias de `dl.google.com` (`Network is unreachable`). La compilación y las pruebas Android quedan a cargo del flujo oficial de `fix-error`.
