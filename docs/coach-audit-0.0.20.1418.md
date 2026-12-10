# Auditoría de Coach 0.0.20 (1418)

## Carga de imágenes y respuesta de la interfaz

- La caché de imágenes de Coil aumenta de 64 MB a 128 MB para evitar
  expulsiones y descargas repetidas al recorrer el catálogo y los avisos.
- Las imágenes de avisos usan caché de memoria, disco y red, sin crossfade
  global; se precargan hasta cuatro miniaturas visibles y no se descargan
  vídeos durante esa precarga.
- La decodificación de imágenes Base64 de avisos y la lectura de orientación
  se ejecutan en `Dispatchers.IO`. Las URLs remotas se entregan a Coil de
  inmediato y no abren una segunda descarga solo para medir la orientación.
- Las miniaturas y el análisis de dimensiones de fotos de soporte se procesan
  fuera del hilo de interfaz, con un límite de dos decodificadores concurrentes.
- Se elimina la animación de entrada de avatares y recursos del catálogo que
  retrasaba la aparición visual aunque el bitmap ya estuviera disponible.

## Información legal y privacidad

- Se actualizaron los textos en español y portugués sobre permisos de
  superposición, captura autorizada y servicio en primer plano: solo se
  solicitan al activar el overlay y el usuario puede detenerlos o revocarlos.
- Se documentó la caché local temporal de imágenes y cómo limpiarla sin
  confundirla con datos remotos de la cuenta.
- Se aclaró que el correo de autenticación no se muestra a otros usuarios y
  que las respuestas visibles de soporte usan el nombre de usuario.
- Se aclararon los diagnósticos técnicos, los reportes privados de fallos, la
  cola local de reintento, la retención máxima y la ausencia de capturas,
  coordenadas y contenido del draft en esos reportes.
- Se aclararon avisos y contenido patrocinado, proveedores externos, uso de
  métricas y el flujo de solicitudes pendientes sin activación duplicada.

## Archivos modificados

- `app/build.gradle.kts`
- `app/src/main/java/com/example/WildRiftApp.kt`
- `app/src/main/java/com/example/data/AppNoticeManager.kt`
- `app/src/main/java/com/example/ui/components/ChampionAvatar.kt`
- `app/src/main/java/com/example/ui/components/NoticeMediaViewer.kt`
- `app/src/main/java/com/example/ui/components/RememberAttachment.kt`
- `app/src/main/java/com/example/ui/components/SupportReportDialog.kt`
- `app/src/main/res/values/startup_information.xml`
- `app/src/main/res/values/strings.xml`
- `app/src/main/res/values-pt/startup_information.xml`
- `app/src/main/res/values-pt/strings.xml`
- `app/src/main/res/values-pt-rBR/strings.xml`

## Verificación

- `git diff --check` terminó correctamente.
- `./gradlew :app:compileDebugKotlin --no-daemon --max-workers=1` terminó
  correctamente.
- No se hizo `git add`, commit, push, merge ni se ejecutó GitHub Actions.
- Se conservaron sin tocar los archivos locales que ya estaban pendientes:
  `.codex-local-pending-integration.md` y `docs/coach-audit-0.0.18.1416.md`.
