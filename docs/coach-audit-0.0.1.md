# Auditoría local de Coach Beta 0.0.1

Fecha: 2026-12-01

## Cambios implementados

- Se separó la activación del overlay de la autenticación real. Una persona sin cuenta es enviada al registro antes de iniciar la captura; no se convierte una sesión invitada en una cuenta iniciada.
- Se amplió la configuración de acceso del Hub para controlar de forma independiente la personalización de tema, información, selección, clasificación, catálogo, usuario, paneles de streamer/creador/patrocinador/soporte y moderación, eliminación de cuenta, planes y cierre de sesión.
- Los administradores conservan acceso a los controles para poder restaurar una opción desactivada.
- La navegación oculta las secciones desactivadas y las páginas bloqueadas muestran un estado explícito en lugar de abrir su contenido.
- Se añadieron las etiquetas y traducciones necesarias para español y portugués.
- El identificador de publicación queda en `com.wrcoach`; `versionName` se mantiene en `0.0.1` y el `versionCode` pasa a `1363`.
- Se separaron las condiciones públicas en `/terminos` y `/pt/termos`, manteniendo el mismo sitio legal que privacidad y eliminación de cuenta.

## Archivos principales

- `app/src/main/java/com/example/data/OverlayAccessPolicy.kt`
- `app/src/main/java/com/example/ui/components/AdminOverlayAccessDialog.kt`
- `app/src/main/java/com/example/ui/components/AdminDashboardDialog.kt`
- `app/src/main/java/com/example/MainActivity.kt`
- `app/src/main/java/com/example/ui/screens/MainDraftingScreen.kt`
- `app/src/main/java/com/example/ui/auth/AuthScreen.kt`
- `app/src/main/assets/translations_ui_pt.json`
- `app/src/test/java/com/example/data/OverlayAccessSnapshotTest.kt`
- `app/build.gradle.kts`
- `app/src/main/AndroidManifest.xml`
- `legal-site/index.html`
- `legal-site/pt/index.html`
- `legal-site/terminos.html`
- `legal-site/pt/termos.html`

## Verificaciones locales

- JSON de traducciones válido.
- `git diff --check` sin errores.
- La prueba Gradle local queda pendiente porque este entorno no tiene descargada la distribución Gradle configurada.
- La validación de configuración de servicios requiere actualizar el cliente Android privado para `com.wrcoach` antes de una compilación conectada.
