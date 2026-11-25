package dev.colmenide.app.ajustes

data class Licencia(val nombre: String, val licencia: String, val web: String)

/** Software de terceros que va dentro de ColmenIDE (ninguno con licencia GPL). */
val LICENCIAS: List<Licencia> = listOf(
    Licencia("Sora Editor (editor de código)", "LGPL-2.1", "https://github.com/Rosemoe/sora-editor"),
    Licencia("Termux terminal-emulator y terminal-view", "Apache-2.0", "https://github.com/termux/termux-app"),
    Licencia("Material Symbols (iconos)", "Apache-2.0", "https://github.com/google/material-design-icons"),
    Licencia("tm-grammars y tm-themes (resaltado)", "MIT", "https://github.com/shikijs/textmate-grammars-themes"),
    Licencia("OkHttp", "Apache-2.0", "https://github.com/square/okhttp"),
    Licencia("kotlinx.coroutines y kotlinx.serialization", "Apache-2.0", "https://github.com/Kotlin/kotlinx.coroutines"),
    Licencia("Jetpack Compose y AndroidX", "Apache-2.0", "https://developer.android.com/jetpack/androidx"),
)
