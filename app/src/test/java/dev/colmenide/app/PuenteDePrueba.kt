package dev.colmenide.app

import java.io.File
import java.net.ServerSocket
import java.nio.file.Files

/** Utilidades de prueba: construye el puente.pyz real y busca puertos libres. */
object PuenteDePrueba {
    val raizProyecto: File = File("..").canonicalFile

    /** Construye puente/dist con el empaquetador real y devuelve el .pyz. */
    val pyz: File by lazy {
        val destino = Files.createTempDirectory("pyz").toFile().resolve("puente.pyz")
        val proceso = ProcessBuilder(
            "python3", File(raizProyecto, "puente/tools/empaquetar.py").path, "--salida", destino.path,
        ).redirectErrorStream(true).start()
        val salida = proceso.inputStream.bufferedReader().readText()
        check(proceso.waitFor() == 0) { "no se pudo empaquetar el puente: $salida" }
        destino
    }

    fun puertoLibre(): Int = ServerSocket(0).use { it.localPort }

    /** Ejecuta bash con los argumentos dados, HOME y entrada; devuelve (código, salida). */
    fun bash(argumentos: List<String>, home: File, entrada: String? = null, directorio: File = home): Pair<Int, String> {
        val pb = ProcessBuilder(listOf("bash") + argumentos).directory(directorio).redirectErrorStream(true)
        pb.environment()["HOME"] = home.path
        val proceso = pb.start()
        proceso.outputStream.use { if (entrada != null) it.write(entrada.toByteArray()) }
        val salida = proceso.inputStream.bufferedReader().readText()
        return proceso.waitFor() to salida
    }
}
