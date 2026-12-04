# Auditoría Coach 0.0.1.1380

## Integración de Google Play Billing para Esencias

- Se reserva la versión de producción `0.0.1.1380` para la integración de compras únicas de paquetes de Esencia Azul y Esencia Naranja con Google Play Billing.
- El código público proporcionado es una clave pública de licencia; no contiene secretos privados y no sustituye la validación de compras del lado del servidor.
- Cada compra se valida en el backend mediante el token de compra y se consume después de conceder las esencias; el cliente no escribe balances ni `premiumUntil`.
- El catálogo usa 19 productos únicos consumibles (`inapp`): `essence_blue_10`, `essence_blue_20`, `essence_blue_30`, `essence_blue_40`, `essence_blue_50`, `essence_blue_60`, `essence_blue_70`, `essence_blue_80`, `essence_blue_90`, `essence_blue_100`, `essence_blue_250`, `essence_blue_500`, `essence_blue_1000`, `essence_orange_1`, `essence_orange_5`, `essence_orange_10`, `essence_orange_25`, `essence_orange_50` y `essence_orange_100`.

## Verificación

- `versionCode`: 1380.
- `versionName`: `0.0.1.1380`.
- La cuenta de servicio de Firebase necesita acceso de Play Console para consultar y gestionar pedidos; no se guarda ninguna clave privada en el APK.
