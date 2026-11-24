package dev.colmenide.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.colmenide.app.configuracion.ConfiguracionViewModel
import dev.colmenide.app.configuracion.PantallaConfiguracion
import dev.colmenide.app.configuracion.Paso
import dev.colmenide.app.ui.Tema

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        val app = Aplicacion.de(this)
        setContent {
            Tema {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val configuracion: ConfiguracionViewModel = viewModel(factory = ConfiguracionViewModel.fabrica(app))
                    val ui by configuracion.ui.collectAsStateWithLifecycle()
                    if (ui.paso != Paso.LISTO) {
                        PantallaConfiguracion(configuracion)
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Text("ColmenIDE está listo", style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                }
            }
        }
    }
}
