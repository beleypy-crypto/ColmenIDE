package dev.colmenide.app.agente

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/** Un servidor local que se hace pasar por un proveedor de IA (`/models` y `/chat/completions`). */
class ServidorIAFalso : AutoCloseable {
    private val servidor = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val urlBase: String get() = "http://127.0.0.1:${servidor.address.port}/v1"

    /** Lo que llegó: método, ruta, cabecera Authorization y cuerpo. */
    class Peticion(val ruta: String, val autorizacion: String?, val cuerpo: String)
    val peticiones = CopyOnWriteArrayList<Peticion>()

    /** Cuando el cliente cierra la conexión a mitad del streaming, se pone en `true`. */
    val clienteSeFue = AtomicBoolean(false)

    init {
        servidor.executor = java.util.concurrent.Executors.newCachedThreadPool()
        servidor.start()
    }

    fun responder(ruta: String, manejador: (HttpExchange, String) -> Unit) {
        // Volver a registrar una ruta sustituye la respuesta anterior (cada prueba puede cambiarla).
        runCatching { servidor.removeContext("/v1$ruta") }
        servidor.createContext("/v1$ruta") { e ->
            val cuerpo = e.requestBody.readBytes().toString(Charsets.UTF_8)
            peticiones += Peticion(ruta, e.requestHeaders.getFirst("Authorization"), cuerpo)
            try {
                manejador(e, cuerpo)
            } catch (_: java.io.IOException) {
                clienteSeFue.set(true)
            } finally {
                e.close()
            }
        }
    }

    fun json(ruta: String, texto: String, codigo: Int = 200) = responder(ruta) { e, _ ->
        val bytes = texto.toByteArray()
        e.responseHeaders.add("Content-Type", "application/json")
        e.sendResponseHeaders(codigo, bytes.size.toLong())
        e.responseBody.write(bytes)
    }

    /** Responde con eventos SSE: cada línea de [lineas] va tal cual, seguida de una línea en blanco. */
    fun sse(ruta: String, lineas: List<String>, pausaMs: Long = 0) = responder(ruta) { e, _ ->
        e.responseHeaders.add("Content-Type", "text/event-stream")
        e.sendResponseHeaders(200, 0)
        lineas.forEach { l ->
            e.responseBody.write("$l\n\n".toByteArray())
            e.responseBody.flush()
            if (pausaMs > 0) Thread.sleep(pausaMs)
        }
    }

    /** Abre el streaming y se queda callado [ms] milisegundos (un modelo que «piensa» sin mandar nada). */
    fun silencioso(ruta: String, ms: Long) = responder(ruta) { e, _ ->
        e.responseHeaders.add("Content-Type", "text/event-stream")
        e.sendResponseHeaders(200, 0)
        e.responseBody.write(": PROCESSING\n\n".toByteArray())
        e.responseBody.flush()
        Thread.sleep(ms)
    }

    override fun close() = servidor.stop(0)
}
