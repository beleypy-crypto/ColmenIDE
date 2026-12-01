package dev.colmenide.app.git

import dev.colmenide.app.puente.CanalPuente
import dev.colmenide.app.puente.ClientePuente
import dev.colmenide.app.puente.Evento
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class GitViewModelFalsoTest {
    private lateinit var principal: ExecutorCoroutineDispatcher

    @Before fun preparar() {
        principal = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        Dispatchers.setMain(principal)
    }

    @After fun terminar() {
        Dispatchers.resetMain()
        principal.close()
    }

    /** Repositorio en memoria con un conflicto y un cambio normal; registra lo que se pide. */
    private class CanalGit(origen: String) : CanalPuente {
        // Se lee desde el hilo de la prueba mientras la app añade llamadas: una lista sincronizada daba
        // ConcurrentModificationException al recorrerla (y la prueba lo contaba como «no pasó a tiempo»).
        val llamadas: MutableList<Pair<String, JsonObject>> = java.util.concurrent.CopyOnWriteArrayList()
        private fun j(t: String) = Json.parseToJsonElement(t).jsonObject
        private val estado = j(
            """{"rama":"main","commit":"abc","upstream":"origin/main","adelante":1,"atras":0,"fusion_en_curso":false,"origen":"$origen",
            "cambios":[{"ruta":"c.txt","original":null,"indice":"U","arbol":"U","conflicto":true,"sin_seguimiento":false},
                       {"ruta":"m.txt","original":null,"indice":".","arbol":"M","conflicto":false,"sin_seguimiento":false}]}""",
        )
        override suspend fun llamar(metodo: String, params: JsonObject): JsonObject {
            llamadas += metodo to params
            return when (metodo) {
                "git.estado" -> estado
                "git.ramas" -> j("""{"ramas":[{"nombre":"main","actual":true}]}""")
                "git.push", "git.pull" -> j("""{"sesion_id":"s1"}""")
                "sesiones.listar" -> j("""{"sesiones":[{"sesion_id":"s1","tipo":"proceso","comando":"git push","cwd":"p","viva":false,"codigo_salida":0,"creada":1,"urls":[]}]}""")
                "sesiones.adjuntar" -> j("""{"historial_b64":"","viva":false,"codigo_salida":0,"urls":[]}""")
                else -> JsonObject(emptyMap())
            }
        }
        override val eventos: Flow<Evento> = emptyFlow()
        override val clientes: Flow<ClientePuente> = emptyFlow()
    }

    private suspend fun esperar(motivo: String, condicion: () -> Boolean) {
        try {
            withTimeout(15.seconds) { while (!condicion()) delay(20) } // holgura con la batería completa
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("No pasó a tiempo: $motivo")
        }
    }

    @Test fun test_preparar_todo_no_toca_los_conflictos() = runBlocking<Unit> {
        val canal = CanalGit("https://github.com/a/b.git")
        val vm = GitViewModel(canal) { null }
        vm.usarProyecto("p")
        // Con los cambios ya cargados (no solo «hay estado»): si no, bajo carga prepararTodo veía la lista vacía.
        esperar("cargado") { vm.ui.value.estado?.cambios?.isNotEmpty() == true && !vm.ui.value.ocupado }
        vm.prepararTodo()
        esperar("preparado") { canal.llamadas.any { it.first == "git.preparar" } }
        val rutas = canal.llamadas.first { it.first == "git.preparar" }.second["rutas"].toString()
        assertEquals("[\"m.txt\"]", rutas)
    }

    @Test fun test_el_token_solo_va_al_servidor_del_origen() = runBlocking<Unit> {
        val cuenta = Credenciales("yo", "ghp_secreto", host = "github.com")
        val propio = CanalGit("https://github.com/a/b.git")
        GitViewModel(propio) { cuenta }.apply {
            usarProyecto("p")
            esperar("cargado") { ui.value.estado != null && !ui.value.ocupado }
            push()
        }
        esperar("push propio") { propio.llamadas.any { it.first == "git.push" } }
        assertTrue(propio.llamadas.first { it.first == "git.push" }.second.containsKey("credenciales"))

        val ajeno = CanalGit("https://otro-servidor.net/a/b.git")
        GitViewModel(ajeno) { cuenta }.apply {
            usarProyecto("p")
            esperar("cargado") { ui.value.estado != null && !ui.value.ocupado }
            pull()
        }
        esperar("pull ajeno") { ajeno.llamadas.any { it.first == "git.pull" } }
        assertFalse(ajeno.llamadas.first { it.first == "git.pull" }.second.containsKey("credenciales"))
    }
}
