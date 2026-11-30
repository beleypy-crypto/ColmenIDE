# Plan 12 — Pruebas en la tableta y pendientes (ColmenIDE 1.4.1)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans (inline) to implement this plan task-by-task.

**Goal:** Que lo que solo se puede probar en la tableta se diagnostique solo (comprobación de la instalación de Python y copia del informe) y cerrar los menores que dejó la revisión final de la 1.4.

**Architecture:** El puente gana `paquetes.diagnostico` (versión de Node, uv, Pyright, Ruff y Pyrefly, con motivo si falta); Ajustes → Python lo muestra con «Copiar informe». `AyudaPython` y la pantalla del espacio se endurecen donde la revisión lo pidió.

**Spec:** Petición del dueño («empieza con el 1 y el 2» de las sugerencias) y `final-review.md` de la 1.4 (menores diferidos).

## Global Constraints
- Rama `ccr-0d27c8dc-0zlqc7`; sin PR. Sin identificadores de modelo en commits. Español sencillo.
- Versión `1.4.1` (versionCode 11); puente `0.1.6`.
- El informe no incluye rutas del usuario fuera de `~/proyectos`, token ni datos personales.

## Review Focus
1. Comprobación con Node ausente / Pyright sin Node / un programa que se cuelga: nunca cuelga el puente (tiempo máximo por programa) y dice qué instalar.
2. Cambiar de motor mientras uno arranca: queda el elegido, sin dos motores de tipos a la vez.
3. Renombrar mientras se sigue escribiendo: no se aplican posiciones viejas.
4. Un docstring con «(» no dispara peticiones de firma.

### Task 1: Puente — `paquetes.diagnostico`
Files: `puente/src/puente/paquetes.py`, `puente/src/puente/__init__.py`, `puente/tests/test_paquetes.py`.
Produces: `paquetes.diagnostico {}` → `{"comprobaciones": [{id, nombre, ok, detalle}]}` con ids `node, uv, pyright, ruff, pyrefly`; cada programa con tope de 10 s.

### Task 2: App — Ajustes → Python → «Comprobar instalación»
Files: `lenguajes/Lenguajes.kt` (`Comprobacion`, `Lenguajes.diagnostico()`), `ajustes/PantallaAjustes.kt`, `ajustes/DialogoDiagnostico.kt`; tests `lenguajes/LenguajesTest.kt`, `HumoTest.kt`.

### Task 3: AyudaPython y renombrado (menores M1–M5, M15, M17)
Files: `lsp/AyudaPython.kt`, `editor/Firmas.kt`, `espacio/EspacioViewModel.kt`, `espacio/PantallaEspacio.kt`; tests `lsp/AyudaPythonTest.kt`, `editor/FirmasTest.kt`, `espacio/EspacioViewModelTest.kt`.

### Task 4: Rendimiento de pantalla y temas (M8, M10)
Files: `espacio/PantallaEspacio.kt`, `espacio/BarrasEditor.kt`, `ajustes/PantallaAjustes.kt`, `MainActivity.kt`, `ui/Temas.kt`.

### Task 5: Entrega 1.4.1
Versiones, lista de comprobación unificada para la tableta (sección 13), suites completas, APK, revisión final, push.
