package dev.miapp.pruebaeditores.web

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import dev.miapp.pruebaeditores.BarraTeclas
import dev.miapp.pruebaeditores.Lenguaje
import dev.miapp.pruebaeditores.MuestrasCodigo
import dev.miapp.pruebaeditores.Tecla
import java.io.ByteArrayInputStream

private const val ORIGEN = "https://appassets.androidplatform.net/assets/web/"

/** Sirve solo los assets locales; cualquier otra petición se bloquea (sin red). */
private class ClienteSoloLocal(private val cargador: WebViewAssetLoader) : WebViewClientCompat() {
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
        cargador.shouldInterceptRequest(request.url)
            ?: WebResourceResponse("text/plain", "utf-8", 403, "Bloqueado", emptyMap(), ByteArrayInputStream(ByteArray(0)))
}

private fun Tecla.comoJs(): String = when (this) {
    is Tecla.Texto -> "editor.insertar(${comoLiteralJs(texto)})"
    Tecla.Tab -> "editor.tab()"
    Tecla.Izquierda -> "editor.mover(\"izquierda\")"
    Tecla.Derecha -> "editor.mover(\"derecha\")"
    Tecla.Arriba -> "editor.mover(\"arriba\")"
    Tecla.Abajo -> "editor.mover(\"abajo\")"
    Tecla.Deshacer -> "editor.deshacer()"
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PantallaWeb(editor: String, lenguaje: Lenguaje, grande: Boolean) {
    val context = LocalContext.current
    val texto = remember(lenguaje, grande) {
        if (grande) MuestrasCodigo.generarArchivoGrande(lenguaje, 5000) else MuestrasCodigo.muestra(lenguaje)
    }
    val vista = remember {
        val cargador = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = ClienteSoloLocal(cargador)
            addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun listo() {
                        post { evaluateJavascript("editor.cargar(${comoLiteralJs(texto)}, \"${lenguaje.id}\")", null) }
                    }
                },
                "Android",
            )
            loadUrl("$ORIGEN$editor.html")
        }
    }
    DisposableEffect(vista) {
        onDispose { vista.destroy() }
    }
    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        AndroidView(factory = { vista }, modifier = Modifier.weight(1f).fillMaxWidth())
        BarraTeclas(alPulsar = { tecla -> vista.evaluateJavascript(tecla.comoJs(), null) })
    }
}
