package dev.colmenide.app.puente

import java.io.InputStream

/** El puente que viaja dentro de la app (assets/puente/), generado al compilar. */
class PuenteEmpaquetado(private val abrirAsset: (String) -> InputStream) {
    fun pyz(): ByteArray = abrirAsset("puente/puente.pyz").use { it.readBytes() }

    fun version(): String = abrirAsset("puente/version").use { it.readBytes().decodeToString().trim() }
}
