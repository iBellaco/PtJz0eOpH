# Coach 1.1.10.626 (1342)

La nieve y el confeti recorren la pantalla con tamaños ajustados a la densidad del dispositivo. Cada partícula completa un número entero de recorridos por ciclo y reaparece fuera del área visible al alcanzar el borde.

El draft de Coach y el Hub permiten desplegar los objetos y las runas del campeón elegido o sugerido. El plan toma la build de su línea y ordena los objetos situacionales según las amenazas presentes. Puede cambiar las botas entre las opciones de esa build y adaptar la última runa secundaria si la página sigue siendo válida. El mismo componente presenta el plan en ambos modos y lo recalcula al cambiar los datos del draft abierto.

Las etiquetas de riesgo admiten varias líneas y nombran a los enemigos seleccionados con una debilidad documentada, incluidos encuentros entre líneas. Las alternativas añadidas por puntuación para completar el catálogo se distinguen de las referencias documentadas.

## Archivos y verificaciones

- Animación en `SeasonalEffectsLayer.kt`.
- Selección de objetos, botas y runas en `DraftBuildPolicy.kt` y el modelo de `Champion.kt`. Presentación en `DraftBuildAdvice.kt`, `DraftAnalysisTab.kt` y `FloatingDraftCoachView.kt`, con recursos en español y portugués.
- Evaluación de riesgos en `ChampionRoleMatchupAdvisor.kt`, `CoachMatchupRanking.kt`, `DraftScoringPolicy.kt`, `WildRiftRepository.kt` y `DraftRecommendationBadge.kt`.
- Pruebas de continuidad al cerrar el ciclo, sustitución de runas y botas, riesgos individuales y múltiples, y actualización de la build abierta en español y portugués.
- Verificaciones de recursos localizados, contenido generado y textos portugueses. La percepción visual en teléfonos y tablets físicos queda pendiente.
