package dev.colmenide.app.lsp

import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ClientePuente
import dev.colmenide.app.puente.Evento
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import kotlin.time.Duration.Companion.seconds

class ClienteLspTest {
    /** Canal que contesta initialize y apunta todo lo que se envía; nunca responde a otras peticiones. */
    private class Canal : CanalPuente {
        val enviados: MutableList<JsonObject> = java.util.concurrent.CopyOnWriteArrayList() // se recorre mientras otro hilo añade
        val ev = MutableSharedFlow<Evento>(extraBufferCapacity = 16)
        override suspend fun llamar(metodo: String, params: JsonObject): JsonObject {
            if (metodo == "lsp.iniciar") return Json.parseToJsonElement("""{"lsp_id":"l","ruta":"/r"}""").jsonObject
            if (metodo == "lsp.enviar") {
                val m = params["mensaje"]!!.jsonObject
                enviados += m
                if (m["method"]?.jsonPrimitive?.content == "initialize") {
                    ev.tryEmit(Evento("lsp.mensaje", Json.parseToJsonElement("""{"lsp_id":"l","mensaje":{"id":${m["id"]},"result":{}}}""").jsonObject))
                }
            }
            return JsonObject(emptyMap())
        }
        override val eventos: Flow<Evento> get() = ev
        override val clientes: Flow<ClientePuente> = emptyFlow()
    }

    @Test fun test_cancelar_una_peticion_avisa_al_servidor() = runBlocking<Unit> {
        val canal = Canal()
        val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val c = ClienteLsp(canal, "pyrefly", "p", alcance)
        c.iniciar({ JsonObject(emptyMap()) })
        val trabajo = launch(Dispatchers.Default) { c.pedir("textDocument/completion", JsonObject(emptyMap())) }
        withTimeout(5.seconds) { while (canal.enviados.none { it["method"]?.jsonPrimitive?.content == "textDocument/completion" }) delay(10) }
        trabajo.cancel()
        withTimeout(5.seconds) { while (canal.enviados.none { it["method"]?.jsonPrimitive?.content == "\$/cancelRequest" }) delay(10) }
        assertTrue(true)
    }
}
