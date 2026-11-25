package dev.colmenide.app.vista

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.colmenide.app.R
import dev.colmenide.app.ui.BotonIcono

/** Vista previa de una web que sirve el proyecto (solo direcciones de este teléfono). */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PantallaVistaPrevia(url: String, alAtras: () -> Unit) {
    val contexto = LocalContext.current
    val inicial = remember(url) { urlVistaPrevia(url) ?: "http://127.0.0.1/" }
    var actual by remember { mutableStateOf(inicial) }
    var cargando by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var web by remember { mutableStateOf<WebView?>(null) }
    /** Sube para crear un WebView nuevo (si el motor de la web se cerró). */
    var generacion by remember { mutableIntStateOf(0) }
    var motorCaido by remember { mutableStateOf(false) }

    fun abrirFuera(enlace: String) {
        if (!esEnlaceExterno(enlace)) return // file:, intent:… no se abren
        try {
            contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(enlace)))
        } catch (e: ActivityNotFoundException) {
            // Sin navegador instalado: no se hace nada.
        } catch (e: RuntimeException) {
            // Enlace que el sistema no deja abrir.
        }
    }

    fun reintentar() {
        error = false
        if (motorCaido) {
            motorCaido = false
            generacion++
        } else {
            web?.reload()
        }
    }

    BackHandler { if (web?.canGoBack() == true) web?.goBack() else alAtras() }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            BotonIcono(R.drawable.ic_arrow_back, "Volver", onClick = alAtras)
            Text(actual, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            BotonIcono(R.drawable.ic_refresh, "Recargar") { reintentar() }
            BotonIcono(R.drawable.ic_open_in_browser, "Abrir en el navegador") { abrirFuera(actual) }
        }
        if (cargando) LinearProgressIndicator(Modifier.fillMaxWidth())
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (!motorCaido) key(generacion) { AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val enlace = request.url.toString()
                                // Solo lo local se queda dentro; el resto, al navegador del teléfono.
                                if (urlVistaPrevia(enlace) != null) return false
                                abrirFuera(enlace)
                                return true
                            }

                            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                cargando = true
                                actual = url
                            }

                            override fun onPageFinished(view: WebView, url: String) {
                                cargando = false
                            }

                            override fun onReceivedError(view: WebView, request: WebResourceRequest, err: WebResourceError) {
                                if (request.isForMainFrame) {
                                    error = true
                                    cargando = false
                                }
                            }

                            // Si Android cierra el motor de la web, la app sigue viva: se ofrece reintentar.
                            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                web = null
                                motorCaido = true
                                error = true
                                cargando = false
                                return true
                            }
                        }
                        loadUrl(actual)
                        web = this
                    }
                },
                onRelease = { it.destroy() },
                modifier = Modifier.fillMaxSize(),
            ) }
            if (error) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        "No se pudo abrir la página. ¿Sigue en marcha el servidor? Mira su terminal en el proyecto.",
                        textAlign = TextAlign.Center,
                    )
                    Button(onClick = { reintentar() }) { Text("Reintentar") }
                }
            }
        }
    }
}
