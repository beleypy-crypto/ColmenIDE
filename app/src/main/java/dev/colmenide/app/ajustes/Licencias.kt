package dev.colmenide.app.ajustes

data class Licencia(val nombre: String, val licencia: String, val web: String)

/** Software de terceros que va dentro de ColmenIDE (ninguno con licencia GPL). */
val LICENCIAS: List<Licencia> = listOf(
    Licencia("Sora Editor (editor de código)", "LGPL-2.1", "https://github.com/Rosemoe/sora-editor"),
    Licencia("Termux terminal-emulator y terminal-view", "Apache-2.0", "https://github.com/termux/termux-app"),
    Licencia("Material Symbols (iconos)", "Apache-2.0", "https://github.com/google/material-design-icons"),
    Licencia("tm-grammars y tm-themes (resaltado y temas de color)", "MIT", "https://github.com/shikijs/textmate-grammars-themes"),
    Licencia("Temas: VS Code Dark+/Light+, Monokai, Dracula, One Dark Pro, GitHub, Tokyo Night, Nord, Solarized, Catppuccin, Gruvbox, Night Owl, Ayu, Rosé Pine, Synthwave '84, Vesper, Min", "MIT", "https://github.com/shikijs/textmate-grammars-themes/blob/main/packages/tm-themes/README.md"),
    Licencia("Fira Code (letra)", "SIL OFL 1.1", "https://github.com/tonsky/FiraCode"),
    Licencia("JetBrains Mono (letra)", "SIL OFL 1.1", "https://github.com/JetBrains/JetBrainsMono"),
    Licencia("Cascadia Code (letra)", "SIL OFL 1.1", "https://github.com/microsoft/cascadia-code"),
    Licencia("Source Code Pro (letra)", "SIL OFL 1.1", "https://github.com/adobe-fonts/source-code-pro"),
    Licencia("Tema Material Ocean", "Apache-2.0", "https://github.com/material-theme/vsc-material-theme"),
    Licencia("CommonMark (Markdown de ColmenAgent)", "BSD-2-Clause", "https://github.com/commonmark/commonmark-java"),
    Licencia("OkHttp", "Apache-2.0", "https://github.com/square/okhttp"),
    Licencia("kotlinx.coroutines y kotlinx.serialization", "Apache-2.0", "https://github.com/Kotlin/kotlinx.coroutines"),
    Licencia("Jetpack Compose y AndroidX", "Apache-2.0", "https://developer.android.com/jetpack/androidx"),
)
