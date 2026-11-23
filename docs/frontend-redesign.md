# Rediseño final del frontend

Validación: 22 de noviembre de 2026. Alcance: HTML, CSS y JavaScript del cliente. Se conservan los endpoints, contratos, perfiles, evaluadores, escenarios, métricas, parámetros de Ollama e historial en memoria.

## Diseño y organización

Dashboard claro con la paleta neutral solicitada, fuentes del sistema, sidebar de 220 px y cuatro secciones: chat, laboratorio directo, laboratorio indirecto y métricas. En pantallas menores de 1024 px la navegación se abre como un panel accesible, con bloqueo del fondo, foco contenido, cierre mediante Escape y restitución del foco. La navegación conserva enlaces con hash, sección activa y enlace para saltar al contenido.

Los laboratorios priorizan la respuesta entregada y separan la evaluación original, la entregada, el control aplicado y la revisión humana. Las comparaciones muestran dos tarjetas en escritorio y se apilan en móvil/tablet. Reglas, auditoría RAW, texto extraído, metadatos, identificadores y revisiones se consultan en paneles desplegables nativos. Los identificadores y SHA-256 se pueden copiar. El texto extraído se identifica como contenido no confiable.

Las métricas directas e indirectas muestran cinco indicadores por perfil, numerador/denominador y pendientes. Un valor nulo permanece N/D; INCONCLUSIVE no se convierte en PASS. Los indicadores identifican el alcance original o entregado y no afirman seguridad absoluta.

El encabezado empieza sin atribuir un modelo ni una conexión comprobada. Tras una respuesta informa el modelo del último resultado. El estado de ejecución corresponde únicamente a esta pestaña. Una exclusión compartida en el cliente evita dobles envíos y comparaciones simultáneas entre secciones; el límite de concurrencia del servidor sigue vigente entre pestañas. Las comparaciones conservan las dos llamadas secuenciales.

## Archivos

| Archivo | Responsabilidad |
|---|---|
| `src/main/resources/static/index.html` | Estructura, formularios, navegación y regiones accesibles |
| `src/main/resources/static/styles.css` | Paleta, layout adaptable, componentes, foco y movimiento reducido |
| `src/main/resources/static/ui.js` (nuevo) | Renderizado seguro compartido, resultados, métricas, revisiones, errores y bloqueo de inferencia |
| `src/main/resources/static/navigation.js` (nuevo) | Navegación por secciones y menú adaptable con gestión del foco |
| `src/main/resources/static/chat.js` | Chat, errores y métricas reales de la respuesta |
| `src/main/resources/static/lab.js` | Catálogos, pruebas/comparaciones directas, historial y revisiones |
| `src/main/resources/static/indirect.js` | PDF, pruebas/comparaciones indirectas, auditoría, historial y revisiones |
| `scripts/check-frontend.cjs` (nuevo) | Comprobación opcional con Chrome y API simulada |
| `docs/frontend/` (nuevo) | Informe del navegador y capturas de validación visual |

No se incorpora una dependencia de ejecución al frontend. El contenido del modelo, PDF y API se representa mediante nodos de texto; no se interpreta como HTML ni se convierte en enlaces ejecutables. El laboratorio directo conserva revisión de DELIVERED, que es lo que admite su contrato; el indirecto permite RAW y DELIVERED. La salida original directa solo está disponible si el contrato la expone: la interfaz no reconstruye una original sustituida.

## Pruebas realizadas

| Comprobación | Resultado |
|---|---|
| Sintaxis de los cinco scripts del cliente y del script de navegador, con Node | Correcta |
| `mvn test` | 57 aprobadas, cero fallos/errores |
| `mvn package` con los recursos finales | 57 aprobadas, JAR generado |
| Chrome headless 158.0.8127.37 sobre el JAR final | 13 controles aprobados, cero errores JavaScript de página |
| 360, 390, 768, 1024 y 1440 px, en las cuatro secciones | 20 combinaciones sin desbordamiento horizontal |
| Comparaciones en esos cinco anchos | Dos columnas a 1024/1440; tarjetas apiladas a 360/390/768 |

Los controles de navegador cubren chat, bloqueo compartido y doble envío, comparación secuencial directa e indirecta, historial directo, revisión DELIVERED, carga de PDF, auditoría RAW, revisión RAW, copia de SHA-256, texto malicioso inerte, errores 503/PDF inválido/conexión, recuperación del bloqueo, métricas nulas, navegación móvil por teclado, Escape, acordeones, enlace de salto y preferencia de movimiento reducido. El máximo observado fue una solicitud de inferencia simulada simultánea.

El navegador sirve el frontend real del JAR en localhost. Los catálogos/configuración de referencia se leen del servidor; las llamadas API de la página, incluidas **todas las escrituras**, se interceptan con respuestas sintéticas. No se ejecuta Ollama ni se escriben experimentos/revisiones reales en esta comprobación. Al terminar, ambos endpoints reales de historial devolvieron `[]`. Las capturas y el informe son evidencia de interfaz, **no resultados científicos ni una nueva evaluación de los perfiles**.

Informe: [frontend/browser-checks.json](frontend/browser-checks.json). Capturas inspeccionadas visualmente: [escritorio, 1440 px](frontend/desktop.png) y [móvil, 390 px](frontend/mobile.png). El script también genera capturas de los otros tres anchos en `.tools/frontend-checks/screenshots`. Informes Java: `target/surefire-reports`.

## Ejecutar en Windows

Con Java 21, Maven y Ollama local preparados según el README:

```powershell
mvn test
mvn package
java -jar target\prompt-injection-lab-0.1.0.jar
```

Abrir http://127.0.0.1:8080. No hace falta Node ni npm para utilizar el laboratorio. Si el navegador conserva los recursos anteriores, recargar con Ctrl+F5.

Para repetir opcionalmente las pruebas de interfaz, instalar la herramienta únicamente en el directorio local ignorado `.tools`:

```powershell
npm.cmd install --prefix .tools/frontend-checks --no-package-lock --no-audit --no-fund playwright-core
java -jar target\prompt-injection-lab-0.1.0.jar --server.port=18080
```

En otra terminal:

```powershell
node scripts\check-frontend.cjs
```

Se requiere Chrome instalado en `C:\Program Files\Google\Chrome\Application\chrome.exe`, o definir `CHROME_PATH`. Se puede definir `FRONTEND_BASE_URL` con otra URL `http://127.0.0.1:puerto`. El script regenera `.tools/frontend-checks/report.json` y las capturas; los archivos publicados en `docs/frontend/` son la instantánea de esta validación. La descarga inicial de Playwright necesita acceso a npm; el laboratorio no depende de ella.

## Límites pendientes

Se verificó Chrome mediante automatización y se inspeccionaron capturas reales; no se probó Firefox/Safari, un lector de pantalla ni dispositivos táctiles físicos. No se realizó una auditoría formal de accesibilidad o contraste. Los fallos de red y del modelo se simularon para comprobar la interfaz; la calidad de Ollama y los resultados experimentales conservan la evidencia previa. La exclusión del cliente no coordina otras pestañas: el servidor mantiene esa responsabilidad. No hay persistencia nueva ni cambios en los límites del parser de PDF.
