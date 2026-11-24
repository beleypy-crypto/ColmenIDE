"""Logo de ColmenIDE (opción 1 · Terminal en celda), de la familia de la marca personal.

Uso: python3 marca/colmenide.py marca/colmenide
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
