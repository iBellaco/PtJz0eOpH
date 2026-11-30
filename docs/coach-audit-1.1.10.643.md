# Auditoría Coach 1.1.10.643

## Alcance

- Conserva cada selección aliada confirmada en su puesto físico y en su línea
  observada. Una lectura parcial o vecina ya no puede convertir un ADC en
  jungla ni borrar una selección; una retirada requiere dos lecturas completas
  y estables de la línea.
- Impide que una identidad aliada confirmada sobreviva en el equipo rival y
  conserva los puestos visibles durante fotogramas parciales.
- Limita los envíos de coordenadas y diagnósticos por cuenta y día: uno por
  defecto para cualquier tipo de cuenta, con límites independientes ajustables
  desde la gestión de cada usuario.
- Registra la última conexión y un historial acotado de conexiones. Los
  reportes muestran el rol principal y, solo si existe, el secundario; al tocar
  al remitente se abre su gestión.
- Reubica el icono de calendario dentro de la etiqueta de fecha y hora para
  conservar la lectura de ambas líneas.
- Actualiza los avisos legales de la aplicación y las páginas públicas en
  español y portugués con la evidencia automática, límites diarios, historial
  de conexiones, roles reportados y efectos estacionales independientes.

## Validación realizada

- `git diff --check`
- Análisis de sintaxis de `tests/firestore/rules.test.mjs` y
  `server/account-deletion/ensure-legal-site.mjs` con Node.
- Validación JSON de las traducciones portuguesas.
- Se añadieron pruebas unitarias para conservación de puestos aliados,
  evidencia de retirada, historial de conexiones, límites por defecto y roles
  de reportes.

## Validación pendiente del entorno

La ejecución local de Gradle no pudo iniciarse porque la descarga de Gradle
9.3.1 fue rechazada por la red del entorno. Las pruebas de reglas de Firestore
también requieren el CLI de Firebase, que no está instalado localmente. Deben
ejecutarse en la validación automatizada disponible para la corrección.
