# Correcciones de seguridad · Coach 0.0.26 (1424)

Fecha: 12 de diciembre de 2026. Base: main después de la validación 1423.

## Hallazgos corregidos

- S-01: los perfiles completos solo admiten lectura del propietario verificado o administrador. Moderación consulta `moderation_profiles`, una proyección con lista explícita de nombre, rol, rol secundario, baneo y verificación. El servidor sincroniza la proyección mediante evento; se incluye migración paginada para cuentas existentes. Las operaciones siguen comprobando el perfil original mediante reglas.
- S-02: nombres de 3–24 caracteres de alfabeto latino acotado, sin controles, invisibles ni alfabetos confundibles. Normalización NFC en registro. Reglas obligatorias en creación y cambios de los cinco campos de alias. Bloqueo de nombres reservados, incluso acentos, mayúsculas y separadores. Soporte deriva el nombre del perfil y sanea también etiquetas heredadas.
- S-03: se elimina la lectura comodín de videos. Lectura privada por dueño/administrador; publicación para terceros ligada a aprobación, habilitación y vencimiento de un anuncio. Las nuevas cargas usan referencias `gs://`, no enlaces con token. Se comprueba propiedad al presentar el anuncio y se autoriza antes de reutilizar caché. La eliminación de cuenta incluye los permisos de publicación.
- S-04: cada envío de soporte usa una transacción con cuota privada: máximo 20 reportes en ventana de 24 horas y 30 segundos entre envíos. El servidor valida timestamps, contador y asociación al reporte; el cliente no puede borrar/resetear la cuota ni usar un mismo incremento para otro reporte. Límites de título, contenido, conversación y fotografías. Cierre del canal heredado `feedbacks`. Eliminación de duplicación de imágenes en `deviceInfo`. El formulario informa errores reales y no confirma un envío fallido.

## Pruebas

- Suite completa en emuladores aislados de Firestore, Auth y Storage: exit 0. Incluye 75 escenarios de reglas, 37 casos de integración de economía, aislamiento de medios, recuperación/eliminación y patrocinios.
- 56 pruebas unitarias Node del servicio: aprobadas, incluida exclusión de campos privados de la proyección.
- Casos negativos: lectura ajena/moderador, nombres reservados con acentos y separadores, invisibles, longitudes, edición directa, ausencia/reset/reutilización de cuota, límites de contenido y video privado/publicado/deshabilitado.
- Pruebas dirigidas de eliminación de nuevas cuotas/proyecciones/permisos: aprobadas (exit 0), conservando los permisos de publicación de otra cuenta.
- Verificador de versión: 1424 > último release 1423. Dos pruebas del despliegue opcional y siete del clasificador de validación: aprobadas. `git diff --check`: aprobado.
- Android: intentos con JDK 21 completo y SDK 36. Gradle se detuvo en `processDebugNavigationResources` con un error de resolución de módulos (`ModuleVersionResolveException`, `path is null`), antes de ejecutar pruebas. No se declara compilación ni prueba Android local aprobada. Las pruebas `PublicNamePolicyTest` y `SupportIdentityTest` quedan incluidas expresamente en la única validación de fix-error.

## Activación y límites

El push no equivale a desplegar las reglas. Antes de considerar protegida producción, publicar Firestore y Storage, desplegar el sincronizador de proyecciones y ejecutar la migración de moderación; el flujo de permisos incorpora esos pasos. Si el despliegue de Functions se difiere por permisos, la sincronización continua de la vista NO puede declararse activa hasta desplegarlo. La app administrativa externa necesita consultar la vista reducida cuando use sesiones de moderador; administradores conservan acceso autorizado al perfil.

Las reglas no revocan URLs con token que ya se hubieran compartido. Esta revisión no encontró ni revocó tokens de producción; si se identifica una URL privada filtrada, debe revocarse en Storage. Los nuevos envíos no generan ni distribuyen esas URLs. No se hicieron ataques ni cambios en datos de producción.

## Archivos

- `.github/workflows/firestore-rules.yml`
- `.github/workflows/fix-error.yml`
- `app/build.gradle.kts`
- `app/src/main/java/com/example/data/FeedbackRepository.kt`
- `app/src/main/java/com/example/data/ModeratorActivityRepository.kt`
- `app/src/main/java/com/example/data/PublicNamePolicy.kt`
- `app/src/main/java/com/example/data/SupportIdentity.kt`
- `app/src/main/java/com/example/ui/auth/AuthViewModel.kt`
- `app/src/main/java/com/example/ui/components/NoticeMediaViewer.kt`
- `app/src/main/java/com/example/ui/components/SupportReportDialog.kt`
- `app/src/main/java/com/example/util/NoticeMediaStorageManager.kt`
- `app/src/main/res/values-pt/strings.xml`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/PublicNamePolicyTest.kt`
- `firestore.rules`
- `server/account-deletion/media.mjs`
- `server/account-deletion/store.mjs`
- `server/account-deletion/test/emulator.integration.mjs`
- `server/economy/index.mjs`
- `server/economy/migrate-moderation-profiles.mjs`
- `server/economy/policy.mjs`
- `server/economy/profile-projection.mjs`
- `server/economy/service.mjs`
- `server/economy/test/emulator.integration.mjs`
- `server/economy/test/profile-projection.test.mjs`
- `storage.rules`
- `tests/firestore/rules.test.mjs`
- `tests/firestore/storage.test.mjs`
