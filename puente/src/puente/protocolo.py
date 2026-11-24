"""Protocolo JSON del puente: errores tipados y enrutador de métodos."""

import json
import logging
from collections.abc import Awaitable, Callable
from typing import TYPE_CHECKING

if TYPE_CHECKING:
    from puente.servidor import Conexion

log = logging.getLogger("puente")


class ErrorPuente(Exception):
    """Error con código del protocolo y mensaje en español para el usuario."""

    def __init__(self, codigo: str, mensaje: str):
        super().__init__(f"{codigo}: {mensaje}")
        self.codigo = codigo
        self.mensaje = mensaje


Manejador = Callable[[dict, "Conexion"], Awaitable[dict]]


def _error(id_: int | None, codigo: str, mensaje: str) -> str:
    return json.dumps(
        {"id": id_, "error": {"codigo": codigo, "mensaje": mensaje}},
        ensure_ascii=False,
    )


class Enrutador:
    def __init__(self) -> None:
        self._manejadores: dict[str, Manejador] = {}

    def registrar(self, metodo: str, manejador: Manejador) -> None:
        self._manejadores[metodo] = manejador

    async def despachar(self, texto: str, conexion: "Conexion") -> str:
        """Procesa un mensaje y devuelve el JSON de la respuesta."""
        try:
            mensaje = json.loads(texto)
        except ValueError:
            return _error(None, "MENSAJE_INVALIDO", "El mensaje no es JSON válido.")
        if (
            not isinstance(mensaje, dict)
            or not isinstance(mensaje.get("id"), int)
            or isinstance(mensaje.get("id"), bool)
            or not isinstance(mensaje.get("metodo"), str)
        ):
            return _error(
                None,
                "MENSAJE_INVALIDO",
                "El mensaje debe ser un objeto con «id» y «metodo».",
            )
        id_ = mensaje["id"]
        params = mensaje.get("params", {})
        if not isinstance(params, dict):
            return _error(id_, "PARAMS_INVALIDOS", "«params» debe ser un objeto.")
        manejador = self._manejadores.get(mensaje["metodo"])
        if manejador is None:
            return _error(
                id_, "METODO_DESCONOCIDO", f"Método desconocido: {mensaje['metodo']}."
            )
        try:
            resultado = await manejador(params, conexion)
            return json.dumps({"id": id_, "resultado": resultado}, ensure_ascii=False)
        except ErrorPuente as e:
            return _error(id_, e.codigo, e.mensaje)
        except (KeyError, TypeError, ValueError):
            log.exception("Parámetros inválidos en %s", mensaje["metodo"])
            return _error(
                id_, "PARAMS_INVALIDOS", "Faltan parámetros o tienen un tipo incorrecto."
            )
        except Exception:
            log.exception("Error interno en %s", mensaje["metodo"])
            return _error(id_, "INTERNO", "Error interno del puente.")
