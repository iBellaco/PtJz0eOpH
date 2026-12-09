# Auditoría de Coach 0.0.13 (1411)

## Catálogo y compatibilidad

- Se conserva la actualización del catálogo al parche oficial 7.3h: objetos,
  hechizos, traducciones y recomendaciones revisadas.
- Se mantiene `versionCode 1411` y `versionName 0.0.13`, incrementados desde
  la versión anterior antes de ejecutar la validación.

## Corrección del draft manual

- Abrir un slot para editarlo manualmente detiene el Auto-Scan, incrementa la
  generación de escaneo e invalida resultados OCR que todavía estén en vuelo.
- La elección ya no se aplica al primer toque: queda como propuesta y requiere
  confirmar o cancelar explícitamente.
- La selección confirmada se guarda como bloqueo manual, elimina duplicados en
  ambos lados y evita que una lectura tardía vuelva a sobrescribirla.
- Borrar un campeón aplica la misma invalidación antes de modificar el HUD.
- La corrección funciona con Auto-Scan activado o desactivado.

## Diagnóstico operativo

- Las estadísticas separan capturas recibidas, frames procesados y ciclos
  omitidos; calculan tasas efectivas, porcentajes y solicitudes OCR.
- El tiempo efectivo del Auto-Scan se mide por transiciones, sin añadir un
  monitor continuo.
- Se incorpora CPU del proceso Coach, estado térmico con etiqueta legible y
  corriente con signo para distinguir carga de consumo.
- La descarga de batería, carga acumulada y energía solo se consideran fiables
  cuando toda la ventana está desconectada; la corriente y potencia quedan
  identificadas como mediciones del dispositivo completo, no de Coach aislado.
- El diagnóstico sigue siendo puntual y no envía capturas, coordenadas ni datos
  del draft.

## Verificación

- `git diff --check`
- Validadores de catálogo, parche y recursos localizados.
- Pruebas unitarias dirigidas de Auto-Scan, edición manual, décimo pick,
  HUD confirmado y regresiones del Coach.
- No se genera APK ni ZIP local en esta intervención; la validación y los
  artefactos quedan a cargo del flujo del repositorio.
