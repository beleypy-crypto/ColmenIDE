package dev.colmenide.app.agente

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ClienteIATest {
    private val servidor = ServidorIAFalso()

    @After fun cerrar() = servidor.close()

    private fun cliente(tipo: TipoProveedor, clave: String? = "sk-secreta-123") =
        ClienteIAHttp(Proveedor(tipo.name.lowercase(), tipo.name, servidor.urlBase, tipo), servidor.urlBase, clave)

    private fun chunk(texto: String) = """data: {"choices":[{"delta":{"content":${Json.encodeToString(kotlinx.serialization.serializer<String>(), texto)}}}]}"""

    @Test fun test_modelos_de_openai_solo_los_de_chat_y_con_razonamiento() = runBlocking<Unit> {
        servidor.json("/models", """{"object":"list","data":[{"id":"gpt-4o"},{"id":"text-embedding-3-small"},{"id":"whisper-1"},{"id":"dall-e-3"},{"id":"o3-mini"},{"id":"gpt-5.1"},{"id":"gpt-4o-mini-tts"}]}""")
        val m = cliente(TipoProveedor.OPENAI).modelos()
        assertEquals(listOf("gpt-4o", "gpt-5.1", "o3-mini"), m.map { it.id })
        assertEquals(listOf(false, true, true), m.map { it.razonamiento })
        assertEquals("Bearer sk-secreta-123", servidor.peticiones.single().autorizacion)
    }

    @Test fun test_modelos_de_openrouter_con_metadatos() = runBlocking<Unit> {
        servidor.json(
            "/models",
            """{"data":[
              {"id":"openai/gpt-5.1","name":"OpenAI: GPT-5.1","context_length":400000,"supported_parameters":["tools","reasoning","max_tokens"],"architecture":{"output_modalities":["text"]}},
              {"id":"meta-llama/llama-3.3-70b-instruct","name":"Llama 3.3 70B","context_length":131072,"supported_parameters":["tools"],"architecture":{"output_modalities":["text"]}},
              {"id":"google/imagen","name":"Imagen","context_length":0,"architecture":{"output_modalities":["image"]}}]}""",
        )
        val m = cliente(TipoProveedor.OPENROUTER).modelos()
        assertEquals(listOf("meta-llama/llama-3.3-70b-instruct", "openai/gpt-5.1"), m.map { it.id }) // por nombre; sin el de imágenes
        val gpt = m.single { it.id == "openai/gpt-5.1" }
        assertEquals("OpenAI: GPT-5.1", gpt.nombre)
        assertEquals(400000, gpt.contexto)
        assertTrue(gpt.razonamiento)
        assertEquals(true, gpt.herramientas)
        assertFalse(m.single { it.id.startsWith("meta") }.razonamiento)
    }

    @Test fun test_modelos_de_nvidia_sin_los_de_incrustacion_y_sin_esfuerzo() = runBlocking<Unit> {
        servidor.json("/models", """{"object":"list","data":[{"id":"meta/llama-3.1-8b-instruct"},{"id":"nvidia/nv-embedqa-e5-v5"},{"id":"nvidia/llama-3.3-nemotron-super-49b-v1"}]}""")
        val m = cliente(TipoProveedor.NVIDIA).modelos()
        assertEquals(listOf("meta/llama-3.1-8b-instruct", "nvidia/llama-3.3-nemotron-super-49b-v1"), m.map { it.id })
        assertTrue(m.none { it.razonamiento }) // NVIDIA no tiene control de esfuerzo
    }

    @Test fun test_sin_clave_no_manda_authorization() = runBlocking<Unit> {
        servidor.json("/models", """{"data":[{"id":"llama3"}]}""")
        cliente(TipoProveedor.PERSONALIZADO, clave = null).modelos()
        assertNull(servidor.peticiones.single().autorizacion)
    }

    @Test fun test_lista_vacia_o_rara_no_rompe() = runBlocking<Unit> {
        servidor.json("/models", """{"data":[]}""")
        assertEquals(emptyList<ModeloIA>(), cliente(TipoProveedor.OPENAI).modelos())
        servidor.json("/models", "esto no es json")
        try {
            cliente(TipoProveedor.OPENAI).modelos()
            fail("debía fallar")
        } catch (e: ErrorIA) {
            assertEquals(TipoError.FORMATO, e.tipo)
        }
    }

    @Test fun test_conversar_va_trozo_a_trozo_y_ignora_comentarios() = runBlocking<Unit> {
        servidor.sse(
            "/chat/completions",
            listOf(": PROCESSING", chunk("Hola"), """data: {"choices":[{"delta":{"role":"assistant"}}]}""", chunk(" mundo"),
                """data: {"choices":[{"delta":{"reasoning_content":"pensando"}}]}""",
                """data: {"choices":[{"delta":{},"finish_reason":"stop"}],"usage":{"prompt_tokens":12,"completion_tokens":3}}""", "data: [DONE]"),
        )
        val ev = cliente(TipoProveedor.OPENAI).conversar("gpt-4o", listOf(MensajeIA("user", "hola")), null).toList()
        assertEquals("Hola mundo", ev.filterIsInstance<EventoIA.Texto>().joinToString("") { it.trozo })
        val fin = ev.filterIsInstance<EventoIA.Fin>().single()
        assertEquals("stop", fin.motivo)
        assertEquals(12, fin.tokensEntrada)
        assertEquals(3, fin.tokensSalida)
    }

    @Test fun test_lo_que_se_manda_segun_el_proveedor() = runBlocking<Unit> {
        servidor.sse("/chat/completions", listOf("data: [DONE]"))
        val mensajes = listOf(MensajeIA("system", "eres útil"), MensajeIA("user", "hola"))
        fun cuerpo() = Json.parseToJsonElement(servidor.peticiones.last().cuerpo).jsonObject
        val razona = ModeloIA("o3-mini", "o3-mini", null, razonamiento = true, herramientas = null)

        cliente(TipoProveedor.OPENAI).conversar(razona, mensajes, Esfuerzo.ALTO).toList()
        assertEquals("o3-mini", cuerpo()["model"]!!.jsonPrimitive.content)
        assertEquals("true", cuerpo()["stream"]!!.jsonPrimitive.content)
        assertEquals("high", cuerpo()["reasoning_effort"]!!.jsonPrimitive.content)
        assertEquals("system", (cuerpo()["messages"] as kotlinx.serialization.json.JsonArray)[0].jsonObject["role"]!!.jsonPrimitive.content)

        cliente(TipoProveedor.OPENROUTER).conversar(razona, mensajes, Esfuerzo.BAJO).toList()
        assertEquals("low", cuerpo()["reasoning"]!!.jsonObject["effort"]!!.jsonPrimitive.content)
        assertNull(cuerpo()["reasoning_effort"])

        // NVIDIA y los modelos sin razonamiento no reciben el parámetro (podrían rechazar la petición).
        cliente(TipoProveedor.NVIDIA).conversar(razona, mensajes, Esfuerzo.ALTO).toList()
        assertNull(cuerpo()["reasoning_effort"]); assertNull(cuerpo()["reasoning"])
        cliente(TipoProveedor.OPENAI).conversar(ModeloIA("gpt-4o", "gpt-4o", null, false, null), mensajes, Esfuerzo.ALTO).toList()
        assertNull(cuerpo()["reasoning_effort"])
    }

    @Test fun test_errores_con_mensaje_claro_y_sin_la_clave() = runBlocking<Unit> {
        val casos = listOf(401 to TipoError.CLAVE, 403 to TipoError.CLAVE, 402 to TipoError.SALDO, 404 to TipoError.MODELO, 429 to TipoError.LIMITE, 503 to TipoError.SERVIDOR)
        for ((codigo, tipo) in casos) {
            servidor.json("/chat/completions", """{"error":{"message":"detalle del proveedor $codigo"}}""", codigo)
            try {
                cliente(TipoProveedor.OPENAI).conversar("x", listOf(MensajeIA("user", "hola")), null).toList()
                fail("$codigo debía fallar")
            } catch (e: ErrorIA) {
                assertEquals("$codigo", tipo, e.tipo)
                assertTrue(e.message!!.contains("detalle del proveedor $codigo"))
                assertFalse("la clave no debe salir en el error", e.message!!.contains("sk-secreta-123"))
            }
        }
    }

    @Test fun test_error_a_mitad_del_streaming() = runBlocking<Unit> {
        servidor.sse("/chat/completions", listOf(chunk("Hola"), """data: {"error":{"message":"se cayó el modelo"}}"""))
        val recibido = StringBuilder()
        try {
            cliente(TipoProveedor.OPENROUTER).conversar("x", listOf(MensajeIA("user", "hola")), null).collect {
                if (it is EventoIA.Texto) recibido.append(it.trozo)
            }
            fail("debía fallar")
        } catch (e: ErrorIA) {
            assertTrue(e.message!!.contains("se cayó el modelo"))
        }
        assertEquals("Hola", recibido.toString()) // lo ya recibido no se pierde
    }

    @Test fun test_sin_conexion_da_error_de_red() = runBlocking<Unit> {
        val c = ClienteIAHttp(Proveedor("x", "x", "http://127.0.0.1:1/v1", TipoProveedor.PERSONALIZADO), "http://127.0.0.1:1/v1", "k")
        try {
            c.modelos()
            fail("debía fallar")
        } catch (e: ErrorIA) {
            assertEquals(TipoError.RED, e.tipo)
            assertFalse(e.message!!.contains("127.0.0.1:1/v1/models?")) // sin detalles internos
        }
    }

    @Test fun test_cancelar_cierra_la_conexion() = runBlocking<Unit> {
        servidor.responder("/chat/completions") { e, _ ->
            e.responseHeaders.add("Content-Type", "text/event-stream")
            e.sendResponseHeaders(200, 0)
            repeat(200) {
                e.responseBody.write((chunk("x") + "\n\n").toByteArray())
                e.responseBody.flush()
                Thread.sleep(50)
            }
        }
        withTimeout(10_000) {
            val primero = cliente(TipoProveedor.OPENAI).conversar("x", listOf(MensajeIA("user", "hola")), null).first()
            assertTrue(primero is EventoIA.Texto)
        } // first() cancela la colección
        val limite = System.currentTimeMillis() + 5_000
        while (!servidor.clienteSeFue.get() && System.currentTimeMillis() < limite) Thread.sleep(50)
        assertTrue("el servidor debía notar que el cliente se fue", servidor.clienteSeFue.get())
    }

    @Test fun test_detener_corta_enseguida_aunque_el_servidor_este_callado() = runBlocking<Unit> {
        servidor.silencioso("/chat/completions", 6_000)
        val c = cliente(TipoProveedor.OPENROUTER)
        val trabajo = launch(Dispatchers.Default) { c.conversar("m", listOf(MensajeIA("user", "hola")), null).collect { } }
        delay(400)
        val t0 = System.currentTimeMillis()
        trabajo.cancel()
        withTimeout(2_000) { trabajo.join() }
        assertTrue("tardó ${System.currentTimeMillis() - t0} ms", System.currentTimeMillis() - t0 < 1_500)
    }

    @Test fun test_trozos_raros_del_streaming_no_rompen() = runBlocking<Unit> {
        servidor.sse(
            "/chat/completions",
            listOf(
                "data: {\"error\":null,\"choices\":[{\"delta\":{\"content\":\"a\"}}]}",
                "data: {\"choices\":null}",
                "data: {\"choices\":[{\"delta\":{\"content\":null,\"role\":\"assistant\"}}]}",
                "data: {\"choices\":[{\"delta\":{\"content\":[1,2]}}]}",
                "data:{\"choices\":[{\"delta\":{\"content\":\"b\"}}]}",
                "data: [DONE]",
            ),
        )
        val texto = cliente(TipoProveedor.OPENAI).conversar("m", listOf(MensajeIA("user", "x")), null).toList().filterIsInstance<EventoIA.Texto>().joinToString("") { it.trozo }
        assertEquals("ab", texto)
    }

    @Test fun test_respuesta_json_con_error_y_http_200_da_error_claro() = runBlocking<Unit> {
        servidor.json("/chat/completions", """{"error":{"message":"modelo sin cupo"}}""")
        val e = runCatching { cliente(TipoProveedor.OPENAI).conversar("m", listOf(MensajeIA("user", "x")), null).toList() }.exceptionOrNull() as ErrorIA
        assertTrue(e.message!!.contains("modelo sin cupo"))
    }

    // --- Herramientas (function calling) para el modo «Proyecto completo» ---------------------------

    private val leer = Herramienta(
        "leer_archivo", "Lee un archivo",
        Json.parseToJsonElement("""{"type":"object","properties":{"ruta":{"type":"string"}},"required":["ruta"]}""").jsonObject,
    )

    @Test fun test_la_peticion_lleva_las_herramientas_y_los_mensajes_de_herramienta() = runBlocking<Unit> {
        servidor.sse("/chat/completions", listOf("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}", "data: [DONE]"))
        val mensajes = listOf(
            MensajeIA("user", "¿qué hace main.py?"),
            MensajeIA("assistant", "", llamadas = listOf(LlamadaHerramienta("call_1", "leer_archivo", "{\"ruta\":\"main.py\"}"))),
            MensajeIA("tool", "print('hola')", idLlamada = "call_1"),
        )
        cliente(TipoProveedor.OPENROUTER).conversarConHerramientas("m", mensajes, null, listOf(leer)).toList()
        val cuerpo = Json.parseToJsonElement(servidor.peticiones.last().cuerpo).jsonObject
        val tools = cuerpo["tools"]!!.toString()
        assertTrue(tools, tools.contains("\"type\":\"function\"") && tools.contains("\"name\":\"leer_archivo\"") && tools.contains("\"required\""))
        val msgs = cuerpo["messages"]!!.toString()
        assertTrue(msgs, msgs.contains("\"tool_calls\":[{\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"leer_archivo\",\"arguments\":\"{\\\"ruta\\\":\\\"main.py\\\"}\"}}]"))
        assertTrue(msgs, msgs.contains("\"role\":\"tool\",\"content\":\"print('hola')\",\"tool_call_id\":\"call_1\""))
    }

    @Test fun test_sin_herramientas_no_se_manda_tools() = runBlocking<Unit> {
        servidor.sse("/chat/completions", listOf("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}", "data: [DONE]"))
        cliente(TipoProveedor.OPENAI).conversar("m", listOf(MensajeIA("user", "x")), null).toList()
        assertFalse(servidor.peticiones.last().cuerpo.contains("\"tools\""))
    }

    @Test fun test_llamadas_a_herramientas_en_trozos_se_juntan() = runBlocking<Unit> {
        servidor.sse(
            "/chat/completions",
            listOf(
                "data: {\"choices\":[{\"delta\":{\"content\":\"Voy a mirar.\"}}]}",
                "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"c0\",\"type\":\"function\",\"function\":{\"name\":\"leer_archivo\",\"arguments\":\"\"}}]}}]}",
                "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"{\\\"ruta\\\":\"}}]}}]}",
                "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":1,\"id\":\"c1\",\"function\":{\"name\":\"buscar_texto\",\"arguments\":\"{\\\"texto\\\":\\\"def\\\"}\"}}]}}]}",
                "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"\\\"main.py\\\"}\"}}]}}]}",
                "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}",
                "data: [DONE]",
            ),
        )
        val eventos = cliente(TipoProveedor.OPENROUTER).conversarConHerramientas("m", listOf(MensajeIA("user", "x")), null, listOf(leer)).toList()
        assertEquals("Voy a mirar.", eventos.filterIsInstance<EventoIA.Texto>().joinToString("") { it.trozo })
        val llamadas = eventos.filterIsInstance<EventoIA.Herramientas>().single().llamadas
        assertEquals(listOf(LlamadaHerramienta("c0", "leer_archivo", "{\"ruta\":\"main.py\"}"), LlamadaHerramienta("c1", "buscar_texto", "{\"texto\":\"def\"}")), llamadas)
        assertEquals("tool_calls", (eventos.last() as EventoIA.Fin).motivo)
    }

    @Test fun test_llamada_sin_id_recibe_uno_y_la_respuesta_json_tambien_vale() = runBlocking<Unit> {
        servidor.json("/chat/completions", """{"choices":[{"message":{"content":null,"tool_calls":[{"function":{"name":"leer_archivo","arguments":"{\"ruta\":\"a.py\"}"}}]},"finish_reason":"tool_calls"}]}""")
        val eventos = cliente(TipoProveedor.OPENAI).conversarConHerramientas("m", listOf(MensajeIA("user", "x")), null, listOf(leer)).toList()
        val l = eventos.filterIsInstance<EventoIA.Herramientas>().single().llamadas.single()
        assertEquals("leer_archivo", l.nombre)
        assertEquals("{\"ruta\":\"a.py\"}", l.argumentos)
        assertTrue(l.id.isNotBlank())
    }

    @Test fun test_la_ultima_ronda_manda_las_herramientas_con_tool_choice_none() = runBlocking<Unit> {
        servidor.sse("/chat/completions", listOf(chunk("fin"), "data: [DONE]"))
        cliente(TipoProveedor.OPENROUTER).conversarConHerramientas("m", listOf(MensajeIA("user", "x")), null, listOf(leer), sinMasLlamadas = true).toList()
        val cuerpo = Json.parseToJsonElement(servidor.peticiones.last().cuerpo).jsonObject
        assertTrue(cuerpo["tools"] != null)
        assertEquals("\"none\"", cuerpo["tool_choice"].toString())
    }

    @Test fun test_un_id_nuevo_en_el_mismo_indice_es_otra_llamada() = runBlocking<Unit> {
        servidor.sse(
            "/chat/completions",
            listOf(
                "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"a\",\"function\":{\"name\":\"leer_archivo\",\"arguments\":\"{\\\"ruta\\\":\\\"a.py\\\"}\"}}]}}]}",
                "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"b\",\"function\":{\"name\":\"leer_archivo\",\"arguments\":\"{\\\"ruta\\\":\\\"b.py\\\"}\"}}]}}]}",
                "data: [DONE]",
            ),
        )
        val llamadas = cliente(TipoProveedor.OPENROUTER).conversarConHerramientas("m", listOf(MensajeIA("user", "x")), null, listOf(leer)).toList()
            .filterIsInstance<EventoIA.Herramientas>().single().llamadas
        assertEquals(listOf("a", "b"), llamadas.map { it.id })
        assertEquals("{\"ruta\":\"b.py\"}", llamadas[1].argumentos)
    }

    @Test fun test_el_error_http_lleva_su_codigo() = runBlocking<Unit> {
        servidor.json("/chat/completions", """{"error":{"message":"tool choice requires --enable-auto-tool-choice"}}""", codigo = 400)
        try {
            cliente(TipoProveedor.PERSONALIZADO).conversarConHerramientas("m", listOf(MensajeIA("user", "x")), null, listOf(leer)).toList()
            fail("debía fallar")
        } catch (e: ErrorIA) {
            assertEquals(400, e.codigo)
        }
    }
}
