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

    /** Versión del puente que se empaqueta (la de puente/src/puente/__init__.py). */
    val version: String by lazy {
        Regex("VERSION = \"([^\"]+)\"").find(File(raizProyecto, "puente/src/puente/__init__.py").readText())!!.groupValues[1]
    }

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

    /** Guiones falsos de `pkg` y `dpkg-query` (instalan «de mentira» en $HOME/.pkg-falso, tardando [espera] s). */
    fun pkgFalso(home: File, espera: Double = 0.3): File {
        val bin = File(home, "bin-falso").apply { mkdirs() }
        File(bin, "dpkg-query").apply {
            writeText(
                "#!/bin/bash\n" +
                    "estado=\"${'$'}HOME/.pkg-falso\"; shift 3\n" +
                    "for p in \"${'$'}@\"; do grep -qx \"${'$'}p\" \"${'$'}estado\" 2>/dev/null && printf '%s\\tinstalled\\t1.0-%s\\t2048\\n' \"${'$'}p\" \"${'$'}p\"; done\n" +
                    "exit 0\n",
            )
            setExecutable(true)
        }
        File(bin, "pkg").apply {
            writeText(
                "#!/bin/bash\n" +
                    "estado=\"${'$'}HOME/.pkg-falso\"; accion=\"${'$'}1\"; shift\n" +
                    "paquetes=(); saltar=0\n" +
                    "for a in \"${'$'}@\"; do if [ ${'$'}saltar = 1 ]; then saltar=0; continue; fi; case \"${'$'}a\" in -o) saltar=1;; -*) ;; *) paquetes+=(\"${'$'}a\");; esac; done\n" +
                    "for p in \"${'$'}{paquetes[@]}\"; do echo \"${'$'}accion ${'$'}p...\"; sleep $espera\n" +
                    "  if [ \"${'$'}accion\" = install ]; then echo \"${'$'}p\" >> \"${'$'}estado\"; else grep -vx \"${'$'}p\" \"${'$'}estado\" > \"${'$'}estado.t\"; mv \"${'$'}estado.t\" \"${'$'}estado\"; fi; done\n" +
                    "echo hecho\n",
            )
            setExecutable(true)
        }
        File(home, ".pkg-falso").writeText("python\nuv\n")
        return bin
    }

    /**
     * Servidor LSP falso (Python) que se hace pasar por Pyright y Ruff: publica un error en cada
     * línea con «ERROR», sugiere «visto:<texto de la línea hasta el cursor>», pide la configuración
     * «python» y la guarda en $HOME/config-<servidor>.json, y anota cada didOpen en $HOME/lsp.log.
     */
    private val LSP_FALSO = """
        |import json, os, sys
        |nombre = sys.argv[1]
        |casa = os.environ["HOME"]
        |entrada, salida = sys.stdin.buffer, sys.stdout.buffer
        |textos = {}
        |def enviar(obj):
        |    cuerpo = json.dumps(obj).encode()
        |    salida.write(b"Content-Length: %d\r\n\r\n" % len(cuerpo) + cuerpo)
        |    salida.flush()
        |def anotar(linea):
        |    with open(os.path.join(casa, "lsp.log"), "a") as f:
        |        f.write(linea + "\n")
        |def publicar(uri):
        |    lineas = textos[uri].split("\n")
        |    diags = [{"range": {"start": {"line": i, "character": 0}, "end": {"line": i, "character": len(l)}},
        |              "severity": 1 if nombre == "pyright" else 2, "source": nombre.capitalize(),
        |              "message": nombre + ": error en la línea " + str(i + 1) + "\ndetalle"}
        |             for i, l in enumerate(lineas) if "ERROR" in l]
        |    enviar({"jsonrpc": "2.0", "method": "textDocument/publishDiagnostics", "params": {"uri": uri, "diagnostics": diags}})
        |while True:
        |    longitud = None
        |    while True:
        |        linea = entrada.readline()
        |        if not linea:
        |            sys.exit(0)
        |        if linea in (b"\r\n", b"\n"):
        |            break
        |        k, _, v = linea.decode().partition(":")
        |        if k.lower() == "content-length":
        |            longitud = int(v)
        |    msg = json.loads(entrada.read(longitud))
        |    m, p = msg.get("method"), msg.get("params") or {}
        |    if m == "initialize":
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": {"capabilities": {"textDocumentSync": 1, "completionProvider": {}}}})
        |    elif m == "initialized" and nombre == "pyright":
        |        enviar({"jsonrpc": "2.0", "id": "cfg", "method": "workspace/configuration",
        |                "params": {"items": [{"section": "python"}, {"section": "python.analysis"}]}})
        |    elif m is None and msg.get("id") == "cfg":
        |        with open(os.path.join(casa, "config-" + nombre + ".json"), "w") as f:
        |            json.dump(msg.get("result"), f)
        |    elif m == "workspace/didChangeConfiguration":
        |        anotar(nombre + " configuracion")
        |        if nombre == "pyright":
        |            enviar({"jsonrpc": "2.0", "id": "cfg", "method": "workspace/configuration",
        |                    "params": {"items": [{"section": "python"}]}})
        |    elif m == "textDocument/didOpen":
        |        d = p["textDocument"]
        |        textos[d["uri"]] = d["text"]
        |        anotar(nombre + " abrir " + d["uri"])
        |        publicar(d["uri"])
        |    elif m == "textDocument/didChange":
        |        uri = p["textDocument"]["uri"]
        |        textos[uri] = p["contentChanges"][-1]["text"]
        |        if "MORIR_" + nombre.upper() in textos[uri]:
        |            sys.exit(1)
        |        publicar(uri)
        |    elif m == "${'$'}/cancelRequest":
        |        anotar(nombre + " cancelar")
        |    elif m == "textDocument/didClose":
        |        textos.pop(p["textDocument"]["uri"], None)
        |    elif m == "textDocument/completion":
        |        uri, pos = p["textDocument"]["uri"], p["position"]
        |        linea = textos.get(uri, "").split("\n")[pos["line"]][: pos["character"]]
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": {"isIncomplete": False, "items": [
        |            {"label": "visto:" + linea, "kind": 6, "sortText": "b"},
        |            {"label": "print", "kind": 3, "sortText": "a", "detail": "(*values) -> None"}]}})
        |    elif "id" in msg and m is not None:
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": None})
        |""".trimMargin()

    /**
     * Prefijo de Termux falso: `node` y `ruff` lanzan [LSP_FALSO] y existe
     * `lib/node_modules/pyright/langserver.index.js`, así el puente los encuentra como en Termux.
     */
    fun lspFalso(home: File): File {
        val prefijo = File(home, "prefijo")
        val bin = File(prefijo, "bin").apply { mkdirs() }
        val guion = File(home, "lsp_falso.py").apply { writeText(LSP_FALSO) }
        File(bin, "node").apply { writeText("#!/bin/bash\nexec python3 ${guion.path} pyright\n"); setExecutable(true) }
        File(bin, "ruff").apply { writeText("#!/bin/bash\nexec python3 ${guion.path} ruff\n"); setExecutable(true) }
        File(bin, "bash").let { if (!it.exists()) Files.createSymbolicLink(it.toPath(), File("/bin/bash").toPath()) }
        File(prefijo, "lib/node_modules/pyright").apply { mkdirs() }
        File(prefijo, "lib/node_modules/pyright/langserver.index.js").writeText("// falso\n")
        return prefijo
    }

    fun arrancar(
        token: String = "token-de-prueba",
        conPkgFalso: Double? = null,
        guiones: Map<String, String> = emptyMap(),
        conLspFalso: Boolean = false,
        /** Prefijo de Termux de verdad (con lib/node_modules/pyright y bin/ruff, bin/node). */
        prefijoReal: File? = null,
    ): EnMarcha {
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
        val rutas = mutableListOf<String>()
        if (conPkgFalso != null) rutas += pkgFalso(home, conPkgFalso).path
        if (guiones.isNotEmpty()) {
            val bin = File(home, "bin-guiones").apply { mkdirs() }
            guiones.forEach { (nombre, cuerpo) -> File(bin, nombre).apply { writeText(cuerpo); setExecutable(true) } }
            rutas += bin.path
        }
        if (conLspFalso) {
            val prefijo = lspFalso(home)
            pb.environment()["PREFIX"] = prefijo.path
            rutas += File(prefijo, "bin").path
        }
        if (prefijoReal != null) {
            pb.environment()["PREFIX"] = prefijoReal.path
            rutas += File(prefijoReal, "bin").path
        }
        // Sin el LSP falso, que el puente no encuentre un Pyright o un Ruff reales del sistema.
        val base = (System.getenv("PATH") ?: "/usr/bin:/bin").split(":").filterNot { File(it, "ruff").exists() }
        pb.environment()["PATH"] = (rutas + base).joinToString(":")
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
