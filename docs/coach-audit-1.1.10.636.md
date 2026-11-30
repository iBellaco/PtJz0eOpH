# Auditoría de Coach 1.1.10.636

## Corrección del flujo rojo

- El test de la ventana de build usa ahora las etiquetas estables del catálogo para distinguir la runa y el campeón mostrado dentro de la ventana de detalle. Así no falla cuando el mismo nombre también aparece en la explicación contextual.
- La capa global de efectos de temporada toma el idioma persistido del dispositivo. Ya no hereda el idioma temporal de la vista de selección, por lo que Navidad y Año Nuevo se muestran traducidos también después de reiniciar en portugués.

## Validación pendiente

- Se ejecutará de nuevo la validación selectiva tras publicar esta corrección.
