"""Confinamiento de rutas: toda ruta del protocolo es relativa a la raíz."""

import os
from pathlib import Path

from puente.protocolo import ErrorPuente


def _dentro(ruta: str, raiz: str) -> bool:
    return ruta == raiz or ruta.startswith(raiz.rstrip(os.sep) + os.sep)


def resolver(raiz: Path, relativa: str, seguir_enlace_final: bool = True) -> Path:
    """Convierte una ruta relativa a la raíz en una ruta absoluta confinada.

    Rechaza con RUTA_INVALIDA las rutas absolutas, las que contienen NUL y las
    que, normalizadas o con los enlaces resueltos, quedan fuera de la raíz.
    Con ``seguir_enlace_final=False`` el último componente no se resuelve
    (para operar sobre el propio enlace).
    """
    if not isinstance(relativa, str):
        raise ErrorPuente("RUTA_INVALIDA", "La ruta debe ser un texto.")
    if "\0" in relativa:
        raise ErrorPuente("RUTA_INVALIDA", "La ruta contiene un carácter nulo.")
    if relativa.startswith("/"):
        raise ErrorPuente("RUTA_INVALIDA", "La ruta debe ser relativa a la raíz.")
    base = os.path.realpath(raiz)
    candidata = os.path.normpath(os.path.join(base, relativa))
    if not _dentro(candidata, base):
        raise ErrorPuente("RUTA_INVALIDA", "La ruta queda fuera de la raíz.")
    if seguir_enlace_final or candidata == base:
        real = os.path.realpath(candidata)
    else:
        real = os.path.join(
            os.path.realpath(os.path.dirname(candidata)), os.path.basename(candidata)
        )
    if not _dentro(real, base):
        raise ErrorPuente("RUTA_INVALIDA", "La ruta queda fuera de la raíz.")
    return Path(real)
