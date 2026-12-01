package dev.colmenide.app.agente

/** Cómo habla cada proveedor (todos usan el formato «chat completions» de OpenAI; cambia el esfuerzo y la lista de modelos). */
enum class TipoProveedor { OPENAI, NVIDIA, OPENROUTER, PERSONALIZADO }

/** Un proveedor de IA: [urlBase] termina en `/v1` (o equivalente) y de ahí cuelgan `/models` y `/chat/completions`. */
data class Proveedor(val id: String, val nombre: String, val urlBase: String, val tipo: TipoProveedor)

/** Los proveedores que ofrece la app. «Otro» lleva la dirección que escribe el usuario (Groq, DeepSeek, Ollama…). */
val PROVEEDORES: List<Proveedor> = listOf(
    Proveedor("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", TipoProveedor.OPENROUTER),
    Proveedor("nvidia", "NVIDIA NIM", "https://integrate.api.nvidia.com/v1", TipoProveedor.NVIDIA),
    Proveedor("openai", "OpenAI", "https://api.openai.com/v1", TipoProveedor.OPENAI),
    Proveedor("personalizado", "Otro (URL)", "", TipoProveedor.PERSONALIZADO),
)

fun proveedorPorId(id: String?): Proveedor? = PROVEEDORES.firstOrNull { it.id == id }

/** Un modelo que ofrece el proveedor. [razonamiento]: admite elegir esfuerzo; [herramientas] es `null` si no se sabe. */
data class ModeloIA(
    val id: String,
    val nombre: String,
    val contexto: Int?,
    val razonamiento: Boolean,
    val herramientas: Boolean?,
)

/** Una herramienta que el modelo pide usar: [argumentos] es el JSON tal como lo escribió el modelo. */
data class LlamadaHerramienta(val id: String, val nombre: String, val argumentos: String)

/** Una herramienta que se ofrece al modelo; [parametros] es su esquema JSON. */
data class Herramienta(val nombre: String, val descripcion: String, val parametros: kotlinx.serialization.json.JsonObject)

/**
 * Un mensaje de la conversación tal como se manda a la API (`system`, `user`, `assistant` o `tool`).
 * Un `assistant` puede traer [llamadas] a herramientas; un `tool` es la respuesta a la llamada [idLlamada].
 */
data class MensajeIA(
    val rol: String,
    val texto: String,
    val llamadas: List<LlamadaHerramienta> = emptyList(),
    val idLlamada: String? = null,
)

/** Cuánto piensa el modelo antes de responder (solo en los que lo admiten). */
enum class Esfuerzo(val api: String, val etiqueta: String) {
    BAJO("low", "Bajo"),
    MEDIO("medium", "Medio"),
    ALTO("high", "Alto"),
}

sealed interface EventoIA {
    /** Un trozo de la respuesta. */
    data class Texto(val trozo: String) : EventoIA

    /** El modelo pide usar herramientas (llega antes de [Fin]). */
    data class Herramientas(val llamadas: List<LlamadaHerramienta>) : EventoIA

    /** La respuesta terminó; los tokens solo vienen si el proveedor los manda. */
    data class Fin(val motivo: String?, val tokensEntrada: Int?, val tokensSalida: Int?) : EventoIA
}

enum class TipoError { CLAVE, SALDO, MODELO, LIMITE, SERVIDOR, RED, FORMATO, OTRO }

/** Un fallo al hablar con el proveedor, con un mensaje en español que no incluye la clave. */
class ErrorIA(val tipo: TipoError, mensaje: String, /** El código HTTP, si lo hubo. */ val codigo: Int? = null) : Exception(mensaje)
