# Operaciones de esencias de Coach

## Suscripciones Premium desde Android 1427

La aplicación envía cada compra confirmada a `https://coach-economy.barbachavezdiego.workers.dev/v1/premium` con el token de Firebase y un identificador persistente. Cloudflare verifica la sesión, calcula el precio en el servidor y en una transacción de Firestore descuenta las esencias, amplía el plazo y guarda los comprobantes. El cliente conserva el identificador ante una respuesta incierta. Cambiar de idioma o reiniciar la app conserva la misma compra. Los procesos programados siguen atendiendo otras operaciones y solicitudes anteriores.

Para publicar el Worker `coach-economy`, usar `server/economy/cloudflare.mjs` como módulo principal junto con `policy.mjs`, con `nodejs_compat` y fecha de compatibilidad `2026-12-06`. Guardar el JSON de una cuenta de servicio dedicada de `wild-rift-drafting` con acceso de lectura y escritura a Firestore (Cloud Datastore User) en el secreto `FIREBASE_SERVICE_ACCOUNT` del Worker. Conservar ese secreto en los despliegues y no incluirlo en el código, en Android ni en registros. El acceso por IAM requiere mantener las comprobaciones de autorización en el servidor.

`GET /health` indica únicamente si el secreto existe. Verificar el acceso por separado con una cuenta de prueba antes de distribuir la versión. Comprobar el recibo, el saldo y la fecha de vencimiento. La aplicación anterior conserva la dirección de Firebase Functions hasta actualizarse.

## Otras operaciones

El servicio `executeEconomy`, procesado por `worker.mjs`, conserva los canjes, ajustes, suscripciones a creadores, anuncios y la compatibilidad con operaciones anteriores. No se transmiten criptomonedas ni se almacenan claves de billeteras. El operador confirma un pago realizado por otro medio. Debe verificar destino, importe y evidencia del pago antes de marcarlo pagado. Un rechazo devuelve el débito completo una sola vez. El servicio horario existente también devuelve el costo de un anuncio nuevo que no fue aceptado en siete días, previa comprobación del cargo original. Conserva las solicitudes de pago pendientes y elimina las solicitudes ya resueltas cuando vence su retención de 14 días.

## Activación y permisos

1. Mantener la firma de Coach y los Secrets actuales. No copiar claves al proyecto, al ZIP ni a los registros.
2. Ejecutar las pruebas del servicio y `tests/firestore` en el proyecto aislado. La conexión de producción no se utiliza en esos tests.
3. Ejecutar **Support and streamer permissions**, indicando la rama validada. Solo en la primera migración, introducir en `bootstrap_email` el correo del titular existente: se comprueba que esté verificado, habilitado y ya tenga el perfil administrativo protegido. No se conceden permisos por un marco ni se convierten automáticamente los perfiles que dicen ser administradores. Se conservan los claims existentes.
4. El flujo de permisos requiere una identidad de servidor que pueda verificar usuarios, ejecutar transacciones y publicar reglas. Las compras nuevas de Premium usan el Worker de Cloudflare directamente. La cola de compatibilidad conserva las solicitudes antiguas.
5. Verificar la ejecución real del procesador, su marca de disponibilidad y las reglas leídas de vuelta. Las solicitudes son privadas, una pendiente por cuenta; el cliente no puede escribir resultados, saldos ni recibos. El procesador consulta los permisos actuales en Auth y rechaza cuentas suspendidas y sesiones revocadas. Un lease recuperable y el identificador del movimiento evitan un segundo débito tras una interrupción. Abrir de nuevo Coach o renovar la sesión actualiza el claim del titular.

La cuenta de despliegue actual puede publicar reglas, pero no crear índices de Firestore (HTTP 403). El flujo informa esa limitación y continúa con las reglas. Hasta que se conceda a esa cuenta permiso para administrar índices, el procesador lee las solicitudes pendientes por estado, las ordena por antigüedad y procesa un lote limitado; esto evita que una solicitud nueva adelante indefinidamente a otra antigua. La lectura de todo el grupo pendiente puede consumir más cuota que la consulta indexada. Al habilitar el permiso de índices, el mismo flujo intentará publicarlos de nuevo.

La existencia del código, un resultado de emulador o un workflow configurado no demuestran que el servicio esté activo. La app muestra el resultado confirmado por servidor; si el transporte tarda, el mismo identificador se recupera sin crear otro cobro. Los resultados privados de transporte se conservan 24 horas; los comprobantes mantienen su conservación propia. Registrar el resultado real del despliegue en la auditoría de entrega. Ante un fallo, conservar las reglas anteriores y corregir la conexión; nunca introducir un débito local como alternativa. Las versiones antiguas que escribían saldos directamente dejan de hacerlo cuando se activan las reglas nuevas.

## Comprobaciones operativas

- Confirmar el saldo, el importe y la comisión mostrada. Una comisión que cambia antes de enviar provoca una nueva confirmación; no se debita silenciosamente un importe distinto.
- Repetir una petición con su mismo identificador y comprobar un solo comprobante. El mismo ID con otro contenido se rechaza.
- Intentar cobrar desde una sesión sin permisos, suspendida o pendiente de eliminación. No debe aparecer un movimiento.
- Rechazar dos veces un canje: un único reembolso. Una solicitud resuelta no cambia de pagada a rechazada ni viceversa.
- Revisar español y portugués, pagos a creadores y anuncios. Un error de conexión no se anuncia como éxito ni concede una suscripción local.
- Si una compra queda en recuperación por una interrupción, consultar primero el recibo y el movimiento originales en la consola privada. La recuperación reutiliza exactamente el mismo identificador y vuelve a validar permisos y saldo; no crear una segunda compra ni marcar éxito sin el recibo confirmado. Las solicitudes antiguas que aún estén pendientes se migran automáticamente con la misma comprobación.

## Revisión especializada pendiente

Las políticas públicas y las de la app explican captura local, servicios de cuenta, proveedores, soporte y eliminación. Antes de ofrecer canjes o monetización al público, un especialista debe revisar: titular y jurisdicción aplicable; tratamiento y conservación de destinos de pago; prevención de fraude, edades permitidas y obligaciones fiscales; condiciones de los proveedores de USDT/Binance; reglas de Google Play para bienes digitales; derechos de Riot y de las fuentes consultadas. El código no acredita esa revisión ni convierte las esencias en un producto financiero autorizado. Registrar la decisión de habilitar o limitar esas funciones y actualizar las condiciones a esa decisión.
