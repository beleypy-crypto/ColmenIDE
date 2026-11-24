"""Genera el logo de ColmenIDE en SVG a partir de la geometría medida en el boceto."""
import math, sys
from pathlib import Path

FONDO = "#22180C"
AMBAR = "#F5A800"
MIEL = "#FFC53D"
NARANJA = "#E89400"
CREMA = "#FFF3D1"

# Geometría del boceto (lienzo 951): hexágonos con un vértice arriba.
R, PASO_X, PASO_Y = 128.0, 247.0, 213.0
CX, CY = 476.0, 476.0
CELDAS = [  # (dx, dy, radio relativo, color)
    (-PASO_X / 2, -PASO_Y, 1, AMBAR),
    (PASO_X / 2, -PASO_Y, 1, MIEL),
    (-PASO_X, 0, 1, NARANJA),
    (0, 0, 1, CREMA),          # celda activa
    (-PASO_X / 2, PASO_Y, 1, AMBAR),
    (PASO_X / 2, PASO_Y, 1, MIEL),
    (PASO_X * 0.995, 0, 0.5, CREMA),  # celda que sale: el cursor
]
CENTRO_CELDAS = (-0.5, 0.0)  # (476.5, 476) en el boceto: el conjunto ya está centrado

def hexagono(cx, cy, r, redondeo):
    vertices = [(cx + r * math.cos(math.radians(90 + 60 * i)), cy - r * math.sin(math.radians(90 + 60 * i))) for i in range(6)]
    d = []
    for i, (vx, vy) in enumerate(vertices):
        px, py = vertices[i - 1]
        nx, ny = vertices[(i + 1) % 6]
        def hacia(ax, ay):
            lx, ly = ax - vx, ay - vy
            n = math.hypot(lx, ly)
            return vx + lx / n * redondeo, vy + ly / n * redondeo
        a = hacia(px, py)
        b = hacia(nx, ny)
        d.append(("M" if i == 0 else "L") + f"{a[0]:.2f},{a[1]:.2f}")
        d.append(f"Q{vx:.2f},{vy:.2f} {b[0]:.2f},{b[1]:.2f}")
    return "".join(d) + "Z"

def celdas(escala, cx0, cy0, colores=None, solo=None):
    out = []
    for i, (dx, dy, rr, color) in enumerate(CELDAS):
        if solo is not None and i not in solo:
            continue
        r = R * rr * escala
        x, y = cx0 + dx * escala, cy0 + dy * escala
        out.append((i, x, y, r, (colores or {}).get(i, color)))
    return out

def radio_max():
    m = 0
    for dx, dy, rr, _ in CELDAS:
        for k in range(6):
            a = math.radians(90 + 60 * k)
            m = max(m, math.hypot(dx + R * rr * math.cos(a), dy - R * rr * math.sin(a)))
    return m

def glifo_codigo(x, y, r, color):
    """</> dibujado con trazos, centrado en la celda activa."""
    w = r * 0.18
    s = r * 0.42
    return (f'<g fill="none" stroke="{color}" stroke-width="{w:.2f}" stroke-linecap="round" stroke-linejoin="round">'
            f'<polyline points="{x - s * 0.55:.2f},{y - s * 0.6:.2f} {x - s * 1.25:.2f},{y:.2f} {x - s * 0.55:.2f},{y + s * 0.6:.2f}"/>'
            f'<line x1="{x + s * 0.22:.2f}" y1="{y - s * 0.75:.2f}" x2="{x - s * 0.22:.2f}" y2="{y + s * 0.75:.2f}"/>'
            f'<polyline points="{x + s * 0.55:.2f},{y - s * 0.6:.2f} {x + s * 1.25:.2f},{y:.2f} {x + s * 0.55:.2f},{y + s * 0.6:.2f}"/></g>')

def svg(contenido, lado=1024, fondo=FONDO):
    rect = f'<rect width="{lado}" height="{lado}" fill="{fondo}"/>' if fondo else ""
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {lado} {lado}" width="{lado}" height="{lado}">{rect}{contenido}</svg>\n'

def dibujar(escala, cx0, cy0, codigo=False, monocromo=None):
    partes = []
    for i, x, y, r, color in celdas(escala, cx0, cy0):
        red = r * 0.11
        if monocromo:
            if i == 3:  # celda activa hueca, para distinguirla sin color
                partes.append(f'<path fill="{monocromo}" fill-rule="evenodd" d="{hexagono(x, y, r, red)}{hexagono(x, y, r * 0.72, red * 0.72)}"/>')
            else:
                partes.append(f'<path fill="{monocromo}" d="{hexagono(x, y, r, red)}"/>')
        else:
            partes.append(f'<path fill="{color}" d="{hexagono(x, y, r, red)}"/>')
        if codigo and i == 3:
            partes.append(glifo_codigo(x, y, r, monocromo or FONDO))
    return "".join(partes)

if __name__ == "__main__":
    SALIDA = Path(sys.argv[1])
    LADO = 1024
    f = LADO / 951
    cx, cy = LADO / 2 + CENTRO_CELDAS[0] * f, LADO / 2
    # 1) Fiel al boceto (sin la cruz roja), a sangre.
    (SALIDA / "colmenide-logo.svg").write_text(svg(dibujar(f, cx, cy)))
    # 2) Icono adaptable: todo dentro de la zona segura (círculo de 66/108 del lado).
    seguro = (LADO * 33 / 108) * 0.98 / radio_max()
    (SALIDA / "colmenide-icono.svg").write_text(svg(dibujar(seguro, cx, cy)))
    (SALIDA / "colmenide-icono-codigo.svg").write_text(svg(dibujar(seguro, cx, cy, codigo=True)))
    # 3) Capa monocromática (iconos temáticos de Android 13+): solo la forma.
    (SALIDA / "colmenide-monocromo.svg").write_text(svg(dibujar(seguro, cx, cy, monocromo="#000000"), fondo=None))
    # 4) Logotipo horizontal: símbolo + "Colmen" + "IDE".
    s = 0.30
    simb = dibujar(s, 175, 160)
    texto = ('<text x="330" y="196" font-family="Inter Display, Inter, sans-serif" font-weight="800" font-size="118" fill="#FFF3D1">Colmen'
             '<tspan font-family="JetBrains Mono, monospace" font-weight="800" fill="#FFC53D">IDE</tspan></text>')
    (SALIDA / "colmenide-logotipo.svg").write_text(
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1000 320" width="1000" height="320"><rect width="1000" height="320" rx="36" fill="{FONDO}"/>{simb}{texto}</svg>\n')
    print(f"escala segura {seguro / f:.3f} del boceto; radio máximo {radio_max():.1f}")
