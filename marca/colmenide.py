"""Logo de ColmenIDE (opción 1 · Terminal en celda), de la familia de la marca personal.

Uso: python3 marca/colmenide.py marca/colmenide [--android <carpeta drawable>]
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from generar import hexagono, FONDO, AMBAR, MIEL, CREMA  # noqa: E402

LADO = 1024
C = LADO / 2
SEGURO = LADO * 33 / 108 * 0.97  # radio de la zona segura del icono adaptable de Android


def simbolo(cx=C, cy=C, r=SEGURO * 0.98, mono=None):
    """Celda crema con el ">" de la terminal y la celdita cursor de la marca."""
    flecha = (f"{cx - r * 0.42:.1f},{cy - r * 0.30:.1f} {cx - r * 0.08:.1f},{cy:.1f} "
              f"{cx - r * 0.42:.1f},{cy + r * 0.30:.1f}")
    grosor = r * 0.15
    cursor = hexagono(cx + r * 0.30, cy + r * 0.20, r * 0.17, r * 0.17 * 0.12)
    celda = hexagono(cx, cy, r, r * 0.11)
    if mono:  # silueta: la flecha y el cursor recortados de la celda
        return (f'<mask id="recorte"><rect width="{LADO}" height="{LADO}" fill="#fff"/>'
                f'<polyline points="{flecha}" fill="none" stroke="#000" stroke-width="{grosor:.1f}" '
                f'stroke-linecap="round" stroke-linejoin="round"/><path fill="#000" d="{cursor}"/></mask>'
                f'<path mask="url(#recorte)" fill="{mono}" d="{celda}"/>')
    return (f'<path fill="{CREMA}" d="{celda}"/>'
            f'<polyline points="{flecha}" fill="none" stroke="{FONDO}" stroke-width="{grosor:.1f}" '
            f'stroke-linecap="round" stroke-linejoin="round"/>'
            f'<path fill="{AMBAR}" d="{cursor}"/>')


ANDROID_NS = 'xmlns:android="http://schemas.android.com/apk/res/android"'
LADO_ANDROID = 108


def _flecha(cx, cy, r):
    return [(cx - r * 0.42, cy - r * 0.30), (cx - r * 0.08, cy), (cx - r * 0.42, cy + r * 0.30)]


def _poligono_flecha(cx, cy, r):
    """Contorno cerrado de la ">" con grosor fijo (para la capa monocromática, sin trazos)."""
    a, b, c = _flecha(cx, cy, r)
    h = r * 0.15 / 2

    def normal(p, q):
        dx, dy = q[0] - p[0], q[1] - p[1]
        n = (dx * dx + dy * dy) ** 0.5
        return (-dy / n * h, dx / n * h)

    def corte(p1, d1, p2, d2):
        # Intersección de las rectas p1 + t*d1 y p2 + s*d2.
        det = d1[0] * d2[1] - d1[1] * d2[0]
        t = ((p2[0] - p1[0]) * d2[1] - (p2[1] - p1[1]) * d2[0]) / det
        return (p1[0] + t * d1[0], p1[1] + t * d1[1])

    n1, n2 = normal(a, b), normal(b, c)
    d1, d2 = (b[0] - a[0], b[1] - a[1]), (c[0] - b[0], c[1] - b[1])
    puntos = []
    for signo in (1, -1):
        a_ = (a[0] + signo * n1[0], a[1] + signo * n1[1])
        c_ = (c[0] + signo * n2[0], c[1] + signo * n2[1])
        punta = corte(a_, d1, c_, d2)
        lado = [a_, punta, c_]
        puntos += lado if signo == 1 else lado[::-1]
    return "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in puntos) + "Z"


def vectores_android(carpeta):
    """Primer plano y capa monocromática del icono adaptable (108 x 108 unidades)."""
    carpeta = Path(carpeta)
    carpeta.mkdir(parents=True, exist_ok=True)
    c = LADO_ANDROID / 2
    r = SEGURO * 0.98 * LADO_ANDROID / LADO
    celda = hexagono(c, c, r, r * 0.11)
    cursor = hexagono(c + r * 0.30, c + r * 0.20, r * 0.17, r * 0.17 * 0.12)
    flecha = "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in _flecha(c, c, r))
    cabecera = (f'<vector {ANDROID_NS}\n    android:width="108dp" android:height="108dp"\n'
                f'    android:viewportWidth="{LADO_ANDROID}" android:viewportHeight="{LADO_ANDROID}">\n')
    primer_plano = (cabecera
                    + f'    <path android:fillColor="{CREMA}" android:pathData="{celda}"/>\n'
                    + f'    <path android:strokeColor="{FONDO}" android:strokeWidth="{r * 0.15:.2f}" '
                    + 'android:strokeLineCap="round" android:strokeLineJoin="round" '
                    + f'android:pathData="{flecha}"/>\n'
                    + f'    <path android:fillColor="{AMBAR}" android:pathData="{cursor}"/>\n</vector>\n')
    monocromo = (cabecera
                 + f'    <path android:fillColor="#FF000000" android:fillType="evenOdd" '
                 + f'android:pathData="{celda}{_poligono_flecha(c, c, r)}{cursor}"/>\n</vector>\n')
    (carpeta / "ic_launcher_primer_plano.xml").write_text(primer_plano, encoding="utf-8")
    (carpeta / "ic_launcher_monocromo.xml").write_text(monocromo, encoding="utf-8")


def svg(contenido, ancho=LADO, alto=LADO, fondo=FONDO, radio=0):
    rect = f'<rect width="{ancho}" height="{alto}" rx="{radio}" fill="{fondo}"/>' if fondo else ""
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {ancho} {alto}" '
            f'width="{ancho}" height="{alto}">{rect}{contenido}</svg>\n')


if __name__ == "__main__":
    salida = Path(sys.argv[1])
    salida.mkdir(parents=True, exist_ok=True)
    # Icono completo (fondo + símbolo dentro de la zona segura).
    (salida / "colmenide-icono.svg").write_text(svg(simbolo()))
    # Capas del icono adaptable: primer plano (sin fondo) y monocromática (iconos temáticos).
    (salida / "colmenide-primer-plano.svg").write_text(svg(simbolo(), fondo=None))
    (salida / "colmenide-monocromo.svg").write_text(svg(simbolo(mono="#000000"), fondo=None))
    # Símbolo a sangre, para usos fuera de Android (web, redes, documentos).
    (salida / "colmenide-simbolo.svg").write_text(svg(simbolo(r=LADO * 0.46), fondo=None))
    # Logotipo horizontal: símbolo + "Colmen" + "IDE".
    texto = ('<text x="300" y="196" font-family="Inter Display, Inter, sans-serif" font-weight="800" '
             f'font-size="118" fill="{CREMA}">Colmen<tspan font-family="JetBrains Mono, monospace" '
             f'font-weight="800" fill="{MIEL}">IDE</tspan></text>')
    (salida / "colmenide-logotipo.svg").write_text(
        svg(simbolo(cx=160, cy=160, r=118) + texto, ancho=1000, alto=320, radio=36))
    if "--android" in sys.argv:
        vectores_android(sys.argv[sys.argv.index("--android") + 1])
