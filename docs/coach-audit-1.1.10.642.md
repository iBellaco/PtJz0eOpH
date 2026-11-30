# Auditoría de Coach 1.1.10.642

## Evidencia automática

- Un solo baneo confirmado activa el temporizador de evidencia de coordenadas de 51 segundos; no requiere completar diez campeones.
- La evidencia usa el mismo flujo de captura, coordenadas, guardado local y reporte interno que el envío manual anterior.
- Premium con Auto-Scan activo envía el diagnóstico técnico una vez transcurridos 60 segundos; ambos envíos respetan autenticación verificada y límites diarios.

## Superficie de usuario

- El Hub ya no muestra visor, calibrador ni diagnóstico.
- El panel de administración ya no muestra el botón de Visor.
- La información legal en español y portugués documenta capturas automáticas, coordenadas, diagnóstico, recomendaciones contextuales del draft y efectos separados de Navidad/Año Nuevo.

## Verificaciones

- `git diff --check`: correcto.
- Se añadió `AutomaticEvidencePolicyTest` para el disparador con un baneo, la condición de Premium/Auto-Scan y los temporizadores exactos.
- La prueba Gradle focalizada no pudo iniciar en este entorno porque el wrapper necesitó descargar Gradle 9.3.1 y la conexión fue rechazada. Debe repetirse en la validación completa.
