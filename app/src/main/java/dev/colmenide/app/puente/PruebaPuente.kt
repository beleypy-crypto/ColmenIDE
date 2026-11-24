package dev.colmenide.app.puente

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.util.Base64

enum class ResultadoPaso { OK, FALLO, NO_EJECUTADO, INFO }

data class PasoPrueba(val nombre: String, val resultado: ResultadoPaso, val detalle: String)

/** Prueba el puente de punta a punta: lo que pulsa el dueño con el botón «Probar». */
class PruebaPuente(private val cliente: ClientePuente) {

    suspend fun ejecutar(alPaso: (PasoPrueba) -> Unit): List<PasoPrueba> {
        val pasos = mutableListOf<PasoPrueba>()
        var fallo = false
        for ((nombre, accion) in pasos()) {
            val paso = if (fallo) {
                PasoPrueba(nombre, ResultadoPaso.NO_EJECUTADO, "No se ejecutó porque falló un paso anterior.")
            } else {
                runCatching { accion() }.getOrElse { e ->
                    val detalle = if (e is ErrorPuente) "${e.message} (${e.codigo})" else e.message ?: e.toString()
                    PasoPrueba(nombre, ResultadoPaso.FALLO, detalle)
                }.copy(nombre = nombre)
            }
            if (paso.resultado == ResultadoPaso.FALLO) fallo = true
            pasos += paso
            alPaso(paso)
        }
        return pasos
    }

    private fun pasos(): List<Pair<String, suspend () -> PasoPrueba>> = listOf(
        "Conexión y versión" to {
            val info = cliente.llamar("puente.info")
            ok("Puente ${texto(info, "version")}, Python ${texto(info, "python")}")
        },
        "Crear proyecto de prueba" to {
            try {
                cliente.llamar("archivos.crear", buildJsonObject { put("ruta", CARPETA); put("tipo", "carpeta") })
                ok("Se creó la carpeta «$CARPETA».")
            } catch (e: ErrorPuente) {
                if (e.codigo != "YA_EXISTE") throw e
                ok("La carpeta «$CARPETA» ya existía.")
            }
        },
        "Guardar y leer un archivo" to {
            cliente.llamar("archivos.escribir", buildJsonObject { put("ruta", ARCHIVO); put("contenido", PROGRAMA) })
            val leido = texto(cliente.llamar("archivos.leer", buildJsonObject { put("ruta", ARCHIVO) }), "contenido")
            if (leido == PROGRAMA) ok("Se guardó y se leyó «$ARCHIVO» con tildes y emoji.")
            else fallo("Se leyó un contenido distinto al guardado: $leido")
        },
        "Ejecutar Python" to {
            val (codigo, salida) = ejecutarProceso("python3 hola.py", CARPETA)
            if (codigo == 0 && salida.contains(SALUDO)) ok(salida.trim())
            else fallo("Código $codigo. Salida: ${salida.trim().ifBlank { "(vacía)" }}")
        },
        "Git" to {
            val (codigo, salida) = ejecutarProceso("git --version", CARPETA)
            if (codigo == 0) ok(salida.trim()) else fallo("Código $codigo. Salida: ${salida.trim()}")
        },
        "Lenguajes" to {
            try {
                val lenguajes = cliente.llamar("paquetes.catalogo")["lenguajes"]!!.jsonArray.map { it.jsonObject }
                val resumen = lenguajes.joinToString(" · ") { l ->
                    val instalado = l["instalado"]?.jsonPrimitive?.booleanOrNull == true
                    val version = l["version"]?.jsonPrimitive?.contentOrNull
                    "${NOMBRES[texto(l, "id")] ?: texto(l, "id")} ${if (instalado) "✓ ${version.orEmpty()}".trim() else "—"}"
                }
                PasoPrueba("", ResultadoPaso.INFO, resumen)
            } catch (e: ErrorPuente) {
                PasoPrueba("", ResultadoPaso.INFO, "No disponible: ${e.message}")
            }
        },
    )

    /** Abre un proceso en el puente y espera a que termine; devuelve (código, salida en UTF-8). */
    private suspend fun ejecutarProceso(comando: String, cwd: String): Pair<Int, String> = coroutineScope {
        val eventos = Channel<Evento>(Channel.UNLIMITED)
        // Se escucha antes de abrir la sesión: su salida puede llegar antes que la respuesta.
        val oyente = launch(start = CoroutineStart.UNDISPATCHED) { cliente.eventos.collect { eventos.send(it) } }
        try {
            val id = texto(
                cliente.llamar("sesiones.abrir", buildJsonObject {
                    put("tipo", "proceso"); put("comando", comando); put("cwd", cwd)
                }),
                "sesion_id",
            )
            val salida = ByteArrayOutputStream()
            val codigo = withTimeout(60_000) {
                var codigo: Int? = null
                while (codigo == null) {
                    val evento = eventos.receive()
                    if (texto(evento.params, "sesion_id") != id) continue
                    when (evento.nombre) {
                        "sesion.salida" -> salida.write(Base64.getDecoder().decode(texto(evento.params, "datos_b64")))
                        "sesion.terminada" -> codigo = evento.params["codigo_salida"]?.jsonPrimitive?.intOrNull ?: -1
                    }
                }
                codigo
            }
            runCatching { cliente.llamar("sesiones.cerrar", buildJsonObject { put("sesion_id", id) }) }
            codigo to salida.toByteArray().decodeToString()
        } finally {
            oyente.cancel()
        }
    }

    private fun ok(detalle: String) = PasoPrueba("", ResultadoPaso.OK, detalle)
    private fun fallo(detalle: String) = PasoPrueba("", ResultadoPaso.FALLO, detalle)
    private fun texto(objeto: JsonObject, clave: String): String = objeto[clave]?.jsonPrimitive?.contentOrNull.orEmpty()

    companion object {
        const val CARPETA = "prueba-colmenide"
        const val ARCHIVO = "$CARPETA/hola.py"
        const val SALUDO = "¡Hola desde ColmenIDE!"
        const val PROGRAMA = "print('$SALUDO ñ 😀')\n"
        private val NOMBRES = mapOf(
            "python" to "Python", "javascript" to "JavaScript", "java" to "Java", "cpp" to "C++", "rust" to "Rust",
        )
    }
}
