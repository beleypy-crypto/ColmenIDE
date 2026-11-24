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

    /** Un puente real en marcha en un HOME temporal. */
    class EnMarcha(val home: File, val puerto: Int, val token: String, val proceso: Process) {
        val raiz: File get() = File(home, "proyectos")
        // Process.pid() existe en la JVM de las pruebas, pero no en android.jar (con el que se compilan).
        val pid: Long get() = Process::class.java.getMethod("pid").invoke(proceso) as Long
        fun detener() {
            proceso.destroy()
            if (!proceso.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) proceso.destroyForcibly()
            home.deleteRecursively()
        }
    }

    fun arrancar(token: String = "token-de-prueba"): EnMarcha {
        val home = Files.createTempDirectory("home-puente").toFile()
        val estado = File(home, ".puente").apply { mkdirs() }
        val archivoToken = File(estado, "token")
        archivoToken.writeText(token + "\n")
        Files.setPosixFilePermissions(
            archivoToken.toPath(),
            setOf(java.nio.file.attribute.PosixFilePermission.OWNER_READ, java.nio.file.attribute.PosixFilePermission.OWNER_WRITE),
        )
        val puerto = puertoLibre()
        val pb = ProcessBuilder(
            "python3", pyz.path, "--token-archivo", archivoToken.path, "--puerto", puerto.toString(),
            "--raiz", File(home, "proyectos").path, "--dir-estado", estado.path,
        ).redirectError(ProcessBuilder.Redirect.to(File("/dev/null")))
        pb.environment()["HOME"] = home.path
        val proceso = pb.start()
        val linea = proceso.inputStream.bufferedReader().readLine()
        check(linea != null && linea.contains("escuchando en")) { "el puente no arrancó: $linea" }
        return EnMarcha(home, puerto, token, proceso)
    }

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
