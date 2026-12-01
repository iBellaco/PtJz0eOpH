# Auditoría de Coach Beta 0.0.1

Fecha: 2026-12-01

## Versión y comunicación

- `app/build.gradle.kts` usa `versionName = "0.0.1"` y `versionCode = 1362`.
- La interfaz, los reportes y el diagnóstico identifican la aplicación como `Beta 0.0.1`; no se muestra la versión entre paréntesis.
- La información legal en español, portugués y el sitio público explica que la captura visual se limita a la pantalla autorizada del juego y sirve para recalibrar y mejorar el reconocimiento del draft. No se capturan credenciales, audio, otras aplicaciones ni datos personales del juego; los metadatos técnicos o de cuenta se envían por separado solo cuando una función autorizada de soporte los necesita.

## Calibración del Motorola moto g56 5G

Se añadió un perfil físico exclusivo para `motorola / moto g56 5G`, con alias de captura `2400x1080`, `1920x864` y `1280x576`. Conserva las coordenadas medidas del reporte para ambas filas de baneos, los cinco slots rivales y la cabecera.

Las filas aliadas mantienen dos estados: una fila sin selección usa su `Slot X` medido; una fila seleccionada usa la columna de avatar global, donde aparecen el campeón, los hechizos y el nombre. El lector OCR y el alineador de anillos leen la unión de ambos estados y conservan el X de cada fila, evitando que un aliado seleccionado se mueva a otro slot o al lado rival.

## Verificación prevista

- `DeviceDraftProfileTest.motorolaMotoG56ReferenceKeepsEmptyAndSelectedAllyColumnsSeparate`
- `git diff --check`
- Suite de pruebas de Android y workflow `Build and Release APK` en GitHub Actions.

