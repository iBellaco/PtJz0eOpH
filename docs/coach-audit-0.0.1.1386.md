# Auditoría Coach 0.0.1 · código 1386

## Cambios

- Se corrigió el contraste de controles coloreados en todos los temas. Los filtros, chips, botones, insignias y acciones que usan los acentos cian, dorado o colores dinámicos calculan ahora un primer plano legible sobre su fondo real.
- La corrección cubre la lista de clasificación —incluido el selector Global—, historial, catálogo, runas, hechizos, selección, soporte, paneles de roles, compras y diálogos.
- Los botones animados también publican automáticamente un color de contenido legible para evitar que texto e iconos desaparezcan al cambiar de tema.
- El diagnóstico automático queda en 120 segundos continuos de Auto-Scan para cuentas Premium, con sus avisos y prueba actualizados.

## Verificación

- Se añadió una prueba de contraste que recorre todos los temas y valida el primer plano de los acentos de controles con una relación mínima de 4.5:1.
- La ejecución remota de validación se lanzará una sola vez después de cancelar la ejecución anterior.
