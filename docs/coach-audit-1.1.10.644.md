# Auditoría Coach 1.1.10.644

## Alcance

- La gestión de cada cuenta ahora muestra, por separado, cuántos envíos de
  coordenadas y diagnósticos se han usado hoy y su límite diario.
- Los dos contadores se pueden ajustar entre cero y el límite configurado. Al
  reducir un contador a cero se devuelve el cupo de hoy; al aumentar el límite
  se habilitan más envíos para esa cuenta.
- El conteo se calcula con los mismos registros diarios que protegen el envío
  desde cualquier dispositivo, por lo que una fecha anterior aparece como
  cero y no bloquea el nuevo día.
- Se regeneró el catálogo de portugués después de incorporar los textos de
  gestión, para que la comprobación de contenido generado coincida con los
  recursos publicados.

## Validación realizada

- `git diff --check`
- `python3 .github/scripts/validate-localized-resources.py`
- `python3 .github/scripts/validate-patch-content.py`
- `python3 tools/update-champion-builds.py --check`
- `bash tools/audit-portuguese.sh`
- Pruebas de la cuota diaria para uso actual, fecha vencida, reinicio y
  reservas ajustadas por gestión.

## Validación pendiente del entorno

La prueba local de Gradle no pudo iniciarse porque la red del entorno rechazó
la descarga de Gradle 9.3.1. La validación automatizada debe compilar las
pruebas de Android en un entorno con esa distribución disponible.
