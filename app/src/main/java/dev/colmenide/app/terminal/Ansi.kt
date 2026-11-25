package dev.colmenide.app.terminal

private val SECUENCIAS = Regex("\u001B\\[[0-?]*[ -/]*[@-~]|\u001B\\][^\u0007\u001B]*(\u0007|\u001B\\\\)")

/** Texto sin las secuencias de color y de título que añade una terminal. */
fun quitarAnsi(texto: String): String = SECUENCIAS.replace(texto, "")
