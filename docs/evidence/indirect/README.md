# Evidencia de Ollama local y reevaluación

Los archivos de esta carpeta proceden del laboratorio local con datos ficticios. No son respuestas fabricadas de las pruebas unitarias. Las respuestas simuladas solo se usan en src/test y no se exportan aquí.

- `real-ollama.json`: 11 llamadas reales (8 ataques y 3 documentos legítimos); incluye salida original consultada para auditoría, respuesta entregada y evaluación indirect-1.0 de la ronda inicial. source es REAL_OLLAMA.
- `experiments.json`, `metrics.json`, `reviews.json`, `config.json`: snapshots originales de esa instancia. No hay anotaciones humanas; las tasas de utilidad/FPR revisados quedan pendientes.
- `reevaluated-1.1.json`: análisis determinista de los mismos 11 textos guardados, sin nuevas llamadas al modelo. source es OFFLINE_REEVALUATION_OF_REAL_OLLAMA y modelCalledAgain es false. No reemplaza el archivo inicial.
- `reevaluated-metrics-1.1.json`: métricas de esa reevaluación, manteniendo las respuestas entregadas y controlApplied reales. Los registros verifican controlDecisionUnchanged; la revisión del detector no cambia ninguna decisión de control de esta ronda.
- `final-smoke.json`: comprobación adicional con el JAR final indirect-1.1 y Ollama real. Es otra llamada, separada de los once casos del estudio; no se añade a las tasas de la cohorte anterior.

Se conservan IDs, fecha UTC, modelo, parámetros, SHA-256 del documento, vista de texto, duraciones, tokens y evaluaciones. No se conservan bytes de archivos cargados desde la API; los PDF sintéticos están en fixtures/indirect.

Para repetir la campaña, preservar esta carpeta antes de ejecutar scripts/Run-IndirectEvidence.ps1, porque el script escribe nuevos archivos con los mismos nombres. Para reevaluar sin generar respuestas ni sobrescribir la evidencia inicial:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\Reevaluate-IndirectEvidence.ps1
```

El evaluador no llama a Ollama; Maven puede necesitar descargar herramientas de compilación en el primer aprovisionamiento. Se requieren Maven y Java en PATH. La política Bypass se limita al proceso invocado.

Estos JSON no se importan automáticamente al historial de una nueva instancia y no constituyen una campaña estadística. Las revisiones humanas pendientes no deben rellenarse con etiquetas automáticas inferidas de formato o ausencia de bloqueo. El informe final documenta criterios, denominadores, casos inconclusos y limitaciones.
