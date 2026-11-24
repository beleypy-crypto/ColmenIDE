# Hoja de ruta de implementación

**Diseño:** `docs/superpowers/specs/2026-11-24-editor-android-design.md`

El diseño abarca varios subsistemas independientes, así que se divide en seis
planes. Cada uno termina en algo que funciona y se puede probar por sí solo.
Los planes 1 y 2 no dependen entre sí y pueden avanzar en paralelo. Los planes
3 a 6 se escriben en detalle cuando terminan los anteriores, porque dependen de
sus resultados (sobre todo del editor elegido en el plan 1).

| # | Plan | Entrega | Depende de | Estado |
|---|------|---------|------------|--------|
| 1 | [Prueba de editores](2026-11-24-plan-1-prueba-de-editores.md) | APK de prueba con Sora, CodeMirror 6 y Monaco + lista de comprobación. El dueño la ejecuta en su Galaxy y se decide el editor (§6.2) | — | Hecho: **Sora** |
| 2 | [Puente](2026-11-24-plan-2-puente.md) | Puente en Python (archivos, sesiones PTY, Git, paquetes) empaquetado como `puente.pyz`, probado en Linux | — | Hecho (revisión final en curso) |
| 3 | App base | Nombre ColmenIDE, paquete `dev.colmenide.app` e icono adaptable desde `marca/colmenide/` (primer plano, fondo `#22180C` y capa monocromática); configuración inicial guiada (Termux, `allow-external-apps`, permiso `RUN_COMMAND`, procesos secundarios, batería Samsung, instalación del puente); cliente del puente; proyectos; explorador; pestañas; editor Sora; barra de teclas; autoguardado | 1, 2 | Pendiente |
| 4 | Terminal y ejecución | Terminal integrada, botón ▶ Ejecutar con la detección de §6.4, vista previa web | 3 | Pendiente |
| 5 | Git | Panel Git (§6.1) y credenciales con token HTTPS | 3, 4 | Pendiente |
| 6 | Lenguajes y ajustes | Gestor de lenguajes (§6.5), ajustes (letra, tema, estado del puente) | 3, 4 | Pendiente |

Al final de los planes 3 a 6 se entrega un APK instalable para probarlo en el
teléfono.
