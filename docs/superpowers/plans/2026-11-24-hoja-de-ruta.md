# Hoja de ruta de implementación

**Diseño:** `docs/superpowers/specs/2026-11-24-editor-android-design.md`

El diseño abarca varios subsistemas independientes, así que se divide en siete
planes (el antiguo plan 3 se partió en conexión y editor, para probar el puente
en el teléfono cuanto antes). Cada uno termina en algo que funciona y se puede probar por sí solo.
Los planes 1 y 2 no dependen entre sí y pueden avanzar en paralelo. Los planes
3 a 6 se escriben en detalle cuando terminan los anteriores, porque dependen de
sus resultados (sobre todo del editor elegido en el plan 1).

| # | Plan | Entrega | Depende de | Estado |
|---|------|---------|------------|--------|
| 1 | [Prueba de editores](2026-11-24-plan-1-prueba-de-editores.md) | APK de prueba con Sora, CodeMirror 6 y Monaco + lista de comprobación. El dueño la ejecuta en su Galaxy y se decide el editor (§6.2) | — | Hecho: **Sora** |
| 2 | [Puente](2026-11-24-plan-2-puente.md) | Puente en Python (archivos, sesiones PTY, Git, paquetes) empaquetado como `puente.pyz`, probado en Linux | — | Hecho |
| 3 | [Conexión](2026-11-24-plan-3-conexion.md) | App ColmenIDE con icono, configuración guiada de Termux (`allow-external-apps`, permiso `RUN_COMMAND`, procesos secundarios, batería Samsung, paquetes base), instalación y arranque automático del puente, cliente WebSocket y pantalla **Puente** con **Probar** y registro | 2 | Hecho: ColmenIDE 0.1.1 funciona en la tablet (configuración y Probar); faltan las pruebas de resistencia |
| 4 | [Proyectos y editor](2026-11-24-plan-4-proyectos-y-editor.md) | Proyectos, explorador, pestañas, editor Sora, barra de teclas, autoguardado con conflictos | 3 | Hecho (0.2.0) |
| 5 | [Terminal y ejecución](2026-11-24-plan-5-terminal-y-ejecucion.md) | Terminal integrada, botón ▶ Ejecutar con la detección de §6.4, vista previa web | 4 | Hecho (0.3.0) |
| 6 | [Git](2026-11-24-plan-6-git.md) | Panel Git (§6.1), clonar y credenciales con token HTTPS cifradas | 4, 5 | Hecho (0.4.0) |
| 7 | [Lenguajes y ajustes](2026-11-24-plan-7-lenguajes-y-ajustes.md) | Gestor de lenguajes (§6.5), ajustes (letra, tema, cuenta de Git, puente), prueba de humo y [lista de comprobación 1.0](../../pruebas/2026-11-24-prueba-de-colmenide-1.0.md) | 4, 5 | Hecho (1.0.0) |
| 8 | [Ayuda para Python y uv](2026-11-25-plan-8-ayuda-python-y-uv.md) | Arreglo de la sangría, X de la terminal, `.venv` por defecto con uv, sugerencias y errores con Pyright y Ruff (canal LSP del puente) | 7 | Hecho (1.1.0) |
| 9 | [Editor de Python completo](2026-11-25-plan-9-editor-python-completo.md) | Pyrefly + Ruff (sin Node ni npm), auto-import, paquetes que faltan con uv, arreglos, formato, información y definición, salida de instalación visible | 8 | Hecho (1.2.0) |
| 10 | [Moverse por el proyecto](2026-11-29-plan-10-navegacion.md) | Buscar y reemplazar en todo el proyecto, abrir archivo por nombre, funciones y clases del archivo, errores de la terminal que se tocan, comentar líneas, atajos de teclado físico | 9 | Hecho (1.3.0) |
| 11 | [Temas, Pyright y lenguajes](2026-11-30-plan-11-temas-pyright-y-lenguajes.md) | 30 temas generales (interfaz, editor y terminal), letra Fira Code, Pyright con configuración pro (uv + Node), ayuda de parámetros, usos y renombrar en todo el proyecto, migas de pan y barra de estado, Lenguajes con complementos | 10 | Hecho (1.4.0) |
| 12 | [Pruebas en la tableta y pendientes](2026-12-01-plan-12-pruebas-en-tableta-y-pendientes.md) | Comprobación de la instalación de Python con informe, pendientes de la revisión 1.4, rendimiento del editor, lista de prueba unificada | 11 | Hecho (1.4.1) |

Al final de los planes 3 a 7 se entrega un APK instalable para probarlo en el
teléfono.
