# Firma persistente de Coach

La distribución directa de Coach inicia una identidad nueva porque no están
disponibles el keystore ni las credenciales anteriores. La primera instalación
no puede actualizar un APK firmado con otra clave; las versiones posteriores
deben reutilizar esta nueva identidad. No desinstalar ni borrar datos
automáticamente.

La clave nueva se conserva localmente en el keystore generado y debe guardarse
también en un medio privado del propietario. No debe entrar al repositorio, a
los artefactos de Actions, a las cachés ni a publicaciones públicas. Para
Actions se debe cargar su contenido base64 en el secreto indicado más abajo.
No eliminar la copia local hasta confirmar que existe una copia privada segura
y que la restauración del flujo funciona.

La huella SHA-256 pública de la identidad nueva es:
`a9aa61bf1154864b9dfdda48e97bc4c0b1648246ed9962686f169274d91e2bab`.
El APK compilado se verifica con `apksigner` contra esa misma huella antes de
publicarse. La identidad no se regenera en cada ejecución.

Para habilitar la publicación, configura el keystore base64 en el secreto
`COACH_DEBUG_KEYSTORE_BASE64`, la huella en la variable
`COACH_SIGNING_CERT_SHA256`, el alias en `COACH_SIGNING_KEY_ALIAS` y las dos
contraseñas en los secretos `COACH_STORE_PASSWORD` y `COACH_KEY_PASSWORD`.
Los secretos configurados tienen prioridad. Si la ejecución no puede leer esos
secretos, el flujo usa únicamente el borrador privado previsto como respaldo;
ese borrador conserva el mismo keystore, alias y contraseñas, y nunca se
publica. El alias y las contraseñas deben corresponder exactamente al mismo
keystore.

El archivo usa el alias nuevo de la identidad local. Los archivos restaurados
tienen permisos 0600. Los errores nunca imprimen el cuerpo privado, el archivo
de firma ni la salida privada de `keytool`. Las pruebas usan firma efímera y no
solicitan la clave de producción.

Una clave privada no puede recuperarse del certificado incluido en el APK. La
nueva firma permite publicar instalaciones nuevas, pero no actualizar las
instalaciones firmadas con la identidad anterior.
