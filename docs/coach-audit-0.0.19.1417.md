# Auditoría de Coach 0.0.19 (1417)

## Envío privado e inmediato de crasheos

- El manejador global construye el reporte en memoria e intenta enviarlo de
  inmediato con la etiqueta `CRASHEO`, usando una espera máxima de cuatro
  segundos.
- El reporte solo se escribe en la cola local cuando el envío directo falla,
  no hay conexión, Firebase aún no está disponible o la sesión no está
  verificada. La cola se reintenta al abrir la aplicación nuevamente.
- Los reportes pendientes se envían sin copia en la bandeja del usuario y sin
  guardar una conversación local cuando el envío ya fue exitoso.
- Se reforzaron las consultas de bandeja y notificaciones para excluir
  reportes `adminOnly`, `DIAGNOSTICO` y `CRASHEO`.
- La regla `CRASHEO` queda restringida a administración. El contenido incluye
  excepción, mensaje depurado, ubicación, stack trace, causa, versión,
  dispositivo, Android, hilo y eventos técnicos; no adjunta capturas,
  coordenadas ni datos del draft.
- Se actualizó el aviso legal en español y portugués para explicar el envío
  inmediato y el reintento local únicamente cuando el envío no es posible.

## Archivos modificados

- `app/build.gradle.kts`
- `app/src/main/java/com/example/WildRiftApp.kt`
- `app/src/main/java/com/example/data/FeedbackRepository.kt`
- `app/src/main/java/com/example/data/InboxNotificationPolicy.kt`
- `app/src/main/java/com/example/data/InboxPhoneNotifications.kt`
- `app/src/main/java/com/example/data/SupportConversationPolicy.kt`
- `app/src/main/java/com/example/ui/components/FeedbackReportCard.kt`
- `app/src/main/java/com/example/ui/components/FeedbackReportUtilities.kt`
- `app/src/main/java/com/example/ui/components/PrivacyPolicyDialog.kt`
- `app/src/main/java/com/example/ui/components/UserInboxDialog.kt`
- `app/src/main/java/com/example/util/CrashLogger.kt`
- `app/src/main/java/com/example/util/SubscriptionManager.kt`
- `app/src/main/res/values/startup_information.xml`
- `app/src/main/res/values-pt/startup_information.xml`
- `app/src/test/java/com/example/InboxPhoneNotificationPolicyTest.kt`
- `app/src/test/java/com/example/SupportAndStreamerPolicyTest.kt`
- `firestore.rules`

## Verificación

- `git diff --check`.
- `:app:compileDebugKotlin --no-daemon --max-workers=1` terminó correctamente.
- `:app:testDebugUnitTest --tests com.example.InboxPhoneNotificationPolicyTest
  --tests com.example.SupportAndStreamerPolicyTest` terminó correctamente.
- La prueba del emulador de Firestore no pudo iniciar porque este entorno no
  tiene instalado el comando `firebase`; no se intentó acceder a datos reales.
- No se adjuntan capturas ni se muestran avisos al usuario al enviar el
  reporte.
