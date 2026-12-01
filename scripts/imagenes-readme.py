#!/usr/bin/env python3
"""Genera las imágenes del README (docs/imagenes/*.svg) con los colores de la marca de ColmenIDE.

Uso: python3 scripts/imagenes-readme.py
"""
import math
import re
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
SALIDA = RAIZ / "docs" / "imagenes"

FONDO = "#22180C"
FONDO2 = "#2E2213"
CREMA = "#FFF3D1"
AMBAR = "#F5A800"
AMBAR_CLARO = "#FFC53D"
SUAVE = "#C9B48A"
SANS = "Inter, 'Segoe UI', Roboto, Helvetica, Arial, sans-serif"
MONO = "'JetBrains Mono', 'Cascadia Code', Menlo, Consolas, monospace"


def simbolo(x: float, y: float, tam: float) -> str:
    """El símbolo de ColmenIDE (celda crema con «>» y celdita cursor) en (x, y) con lado [tam]."""
    texto = (RAIZ / "marca" / "colmenide" / "colmenide-simbolo.svg").read_text()
    interior = re.sub(r"^<svg[^>]*>|</svg>\s*$", "", texto.strip())
    return f'<g transform="translate({x},{y}) scale({tam / 1024:.4f})">{interior}</g>'


def hexagono(cx: float, cy: float, r: float) -> str:
    """Puntos de un hexágono con vértice arriba (como las celdas del logo)."""
    pts = []
    for i in range(6):
        a = math.radians(60 * i - 90)
        pts.append(f"{cx + r * math.cos(a):.1f},{cy + r * math.sin(a):.1f}")
    return " ".join(pts)


def panal(x0: float, y0: float, ancho: float, alto: float, r: float, centro_x: float) -> str:
    """Un panal tenue que se desvanece hacia [centro_x]."""
    w = math.sqrt(3) * r
    h = 1.5 * r
    salida = []
    fila = 0
    y = y0
    while y < y0 + alto + r:
        x = x0 + (w / 2 if fila % 2 else 0)
        while x < x0 + ancho + w:
            d = abs(x - centro_x) / ancho
            op = max(0.0, 0.32 - d * 0.42)
            if op > 0.02:
                salida.append(
                    f'<polygon points="{hexagono(x, y, r - 5)}" fill="none" stroke="{AMBAR}" '
                    f'stroke-opacity="{op:.2f}" stroke-width="2" stroke-linejoin="round"/>'
                )
            x += w
        y += h
        fila += 1
    return "".join(salida)


def svg(ancho: int, alto: int, cuerpo: str, titulo: str) -> str:
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {ancho} {alto}" width="{ancho}" height="{alto}" '
        f'role="img" aria-label="{titulo}"><title>{titulo}</title>{cuerpo}</svg>\n'
    )


def banner() -> str:
    a, h = 1280, 400
    c = [f'<rect width="{a}" height="{h}" rx="28" fill="{FONDO}"/>']
    c.append(f'<clipPath id="r"><rect width="{a}" height="{h}" rx="28"/></clipPath><g clip-path="url(#r)">')
    c.append(panal(560, -20, 760, 460, 46, 1280))
    c.append("</g>")
    c.append(simbolo(78, 72, 256))
    c.append(
        f'<text x="380" y="188" font-family="{SANS}" font-weight="800" font-size="104" fill="{CREMA}">Colmen'
        f'<tspan font-family="{MONO}" font-weight="700" fill="{AMBAR}">IDE</tspan></text>'
    )
    c.append(f'<text x="384" y="248" font-family="{SANS}" font-size="34" fill="{CREMA}" fill-opacity="0.88">Programa de verdad desde tu Android</text>')
    chips = ["Editor", "Terminal", "Git", "IA"]
    x = 384
    for t in chips:
        w = 26 + len(t) * 15
        c.append(f'<rect x="{x}" y="282" width="{w}" height="44" rx="22" fill="{FONDO2}" stroke="{AMBAR}" stroke-opacity="0.55" stroke-width="2"/>')
        c.append(f'<text x="{x + w / 2}" y="311" text-anchor="middle" font-family="{MONO}" font-size="22" fill="{AMBAR_CLARO}">{t}</text>')
        x += w + 14
    return svg(a, h, "".join(c), "ColmenIDE: programa de verdad desde tu Android")


def caja(x, y, w, h, titulo, sub, items, acento=AMBAR) -> str:
    c = [f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="22" fill="{FONDO2}" stroke="{acento}" stroke-opacity="0.6" stroke-width="2"/>']
    c.append(f'<text x="{x + 28}" y="{y + 50}" font-family="{SANS}" font-weight="700" font-size="28" fill="{CREMA}">{titulo}</text>')
    c.append(f'<text x="{x + 28}" y="{y + 82}" font-family="{MONO}" font-size="18" fill="{SUAVE}">{sub}</text>')
    yy = y + 124
    for it in items:
        c.append(f'<polygon points="{hexagono(x + 40, yy - 7, 9)}" fill="{acento}"/>')
        c.append(f'<text x="{x + 62}" y="{yy}" font-family="{SANS}" font-size="21" fill="{CREMA}" fill-opacity="0.92">{it}</text>')
        yy += 38
    return "".join(c)


def flecha(x1, y1, x2, y2, etiqueta, debajo="", doble=True) -> str:
    c = [f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="{AMBAR}" stroke-width="4" stroke-linecap="round"'
         f' marker-end="url(#punta)"{" marker-start=\"url(#punta)\"" if doble else ""}/>']
    mx, my = (x1 + x2) / 2, (y1 + y2) / 2
    if y1 == y2:
        c.append(f'<text x="{mx}" y="{my - 18}" text-anchor="middle" font-family="{MONO}" font-size="19" fill="{AMBAR_CLARO}">{etiqueta}</text>')
        if debajo:
            c.append(f'<text x="{mx}" y="{my + 34}" text-anchor="middle" font-family="{SANS}" font-size="17" fill="{SUAVE}">{debajo}</text>')
    else:
        c.append(f'<text x="{mx + 18}" y="{my + 6}" font-family="{MONO}" font-size="19" fill="{AMBAR_CLARO}">{etiqueta}</text>')
    return "".join(c)


def como_funciona() -> str:
    a, h = 1280, 640
    c = [f'<rect width="{a}" height="{h}" rx="28" fill="{FONDO}"/>']
    c.append(
        f'<defs><marker id="punta" viewBox="0 0 10 10" refX="7" refY="5" markerWidth="5" markerHeight="5" orient="auto-start-reverse">'
        f'<path d="M0,0 L10,5 L0,10 z" fill="{AMBAR}"/></marker></defs>'
    )
    c.append(f'<text x="48" y="64" font-family="{SANS}" font-weight="800" font-size="34" fill="{CREMA}">Cómo funciona</text>')
    c.append(f'<text x="48" y="98" font-family="{SANS}" font-size="20" fill="{SUAVE}">Todo corre en tu teléfono: la app habla con Termux por un puente local.</text>')
    c.append(caja(48, 130, 420, 300, "App ColmenIDE", "Kotlin · Jetpack Compose", ["Editor con resaltado", "Terminal y botón ▶", "Git", "ColmenAgent (IA)"]))
    c.append(caja(812, 130, 420, 300, "Puente en Termux", "Python · solo biblioteca estándar", ["Archivos y búsqueda", "Terminales (PTY)", "Git", "Pyrefly y Ruff (LSP)"]))
    c.append(flecha(486, 260, 794, 260, "WebSocket local", "127.0.0.1 + token"))
    c.append(caja(48, 486, 640, 120, "Proveedor de IA (opcional)", "OpenRouter · NVIDIA NIM · OpenAI · otro", [], acento=AMBAR_CLARO))
    c.append(flecha(258, 434, 258, 480, "HTTPS, con tu clave", doble=False))
    c.append(f'<text x="740" y="534" font-family="{SANS}" font-size="20" fill="{CREMA}" fill-opacity="0.9">Solo se envía lo que tú permites:</text>')
    c.append(f'<text x="740" y="566" font-family="{SANS}" font-size="20" fill="{CREMA}" fill-opacity="0.9">nunca .env, claves ni lo que ignora Git.</text>')
    return svg(a, h, "".join(c), "Cómo funciona ColmenIDE: la app, el puente en Termux y el proveedor de IA")


def funciones() -> str:
    datos = [
        ("{ }", "Editor", ["Resaltado, pestañas, buscar", "y reemplazar, atajos de teclado"]),
        ("py", "Python", ["Autocompletado, errores al escribir,", "ir a la definición y formato"]),
        (">_", "Terminal", ["La de Termux, integrada;", "▶ ejecuta tu archivo o proyecto"]),
        ("git", "Git", ["Estado, diferencias, commits,", "ramas, push y pull"]),
        ("AI", "ColmenAgent", ["Un asistente de IA que", "solo lee tu proyecto"]),
        ("www", "Vista previa", ["Abre las páginas web", "de tu proyecto en la app"]),
    ]
    a, h = 1280, 520
    c = [f'<rect width="{a}" height="{h}" rx="28" fill="{FONDO}"/>']
    cw, ch, gx, gy = 376, 200, 28, 28
    for i, (glifo, titulo, lineas) in enumerate(datos):
        x = 48 + (i % 3) * (cw + gx)
        y = 48 + (i // 3) * (ch + gy)
        c.append(f'<rect x="{x}" y="{y}" width="{cw}" height="{ch}" rx="22" fill="{FONDO2}"/>')
        c.append(f'<polygon points="{hexagono(x + 62, y + 66, 38)}" fill="{CREMA}" stroke="{CREMA}" stroke-width="8" stroke-linejoin="round"/>')
        c.append(f'<text x="{x + 62}" y="{y + 74}" text-anchor="middle" font-family="{MONO}" font-weight="700" font-size="{24 if len(glifo) < 3 else 20}" fill="{FONDO}">{glifo}</text>')
        c.append(f'<polygon points="{hexagono(x + 96, y + 96, 9)}" fill="{AMBAR}"/>')
        c.append(f'<text x="{x + 124}" y="{y + 76}" font-family="{SANS}" font-weight="700" font-size="27" fill="{CREMA}">{titulo}</text>')
        for j, l in enumerate(lineas):
            c.append(f'<text x="{x + 30}" y="{y + 142 + j * 30}" font-family="{SANS}" font-size="20" fill="{SUAVE}">{l}</text>')
    return svg(a, h, "".join(c), "Funciones de ColmenIDE")


if __name__ == "__main__":
    SALIDA.mkdir(parents=True, exist_ok=True)
    for nombre, contenido in {"banner.svg": banner(), "como-funciona.svg": como_funciona(), "funciones.svg": funciones()}.items():
        (SALIDA / nombre).write_text(contenido, encoding="utf-8")
        print("escrito", SALIDA / nombre)
