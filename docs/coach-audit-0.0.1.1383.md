# Auditoría Coach 0.0.1 · código 1383

## Correcciones

- El botón de Esencia Naranja se muestra a quien posee Esencia Naranja o tiene un rol de creador, streamer, moderador, patrocinador o administrador.
- El selector de servidor usa contraste legible para la etiqueta Global en los temas claros y oscuros.
- Las compras Premium usan un documento independiente por operación, por lo que una solicitud anterior no bloquea la confirmación con saldo suficiente.
- Los moderadores pueden responder y cerrar sus propios tickets de soporte con el mismo registro de auditoría exigido a los tickets ajenos; siguen sin poder modificar sus propias cuentas.
- La comprobación del rol moderador en las reglas ya no depende de mayúsculas o minúsculas.
- El diálogo de suscripción muestra el estado pendiente o no confirmado cuando corresponde.

## Archivos

- `app/build.gradle.kts`
- `app/src/main/java/com/example/data/EconomyServiceClient.kt`
- `app/src/main/java/com/example/ui/auth/AuthScreen.kt`
- `app/src/main/java/com/example/ui/components/SubscriptionPlansBottomSheet.kt`
- `app/src/main/java/com/example/ui/screens/TierListTab.kt`
- `firestore.rules`

## Verificación

- `:app:compileReleaseKotlin` terminó correctamente.
- `git diff --check` sin errores.

## Validación pendiente

- Publicación de reglas de acceso de la nube.
- Prueba de compra y respuesta con cuentas reales tras publicar las reglas.
