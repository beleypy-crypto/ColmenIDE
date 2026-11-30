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
     * Servidor LSP falso (Python) que se hace pasar por Pyrefly y Ruff: publica un error en cada
     * línea con «ERROR» (y una pista de severidad 4 en las que tienen «HINT»), sugiere
     * «visto:<texto de la línea hasta el cursor>», «print» y «Path» (con su import como edición
     * extra), pide la configuración «python» y la guarda en $HOME/config-<servidor>.json, y anota
     * cada didOpen en $HOME/lsp.log. «MORIR_PYREFLY» en el texto mata a Pyrefly.
     */
    private val LSP_FALSO = """
        |import json, os, sys, time
        |nombre = sys.argv[1]
        |casa = os.environ["HOME"]
        |entrada, salida = sys.stdin.buffer, sys.stdout.buffer
        |textos = {}
        |jerarquia = None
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
        |              "severity": 1 if nombre == "pyrefly" else 2, "source": nombre.capitalize(), "code": "E" + str(i),
        |              "message": nombre + ": error en la línea " + str(i + 1) + "\ndetalle"}
        |             for i, l in enumerate(lineas) if "ERROR" in l]
        |    if nombre == "pyrefly":
        |        diags += [{"range": {"start": {"line": i, "character": 0}, "end": {"line": i, "character": len(l)}},
        |                   "severity": 4, "source": "Pyrefly", "code": "unused-import", "message": "pista"}
        |                  for i, l in enumerate(lineas) if "HINT" in l]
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
        |        if nombre == "pyright" and os.path.exists(os.path.join(casa, "pyright-roto")):
        |            sys.exit(3)
        |        if nombre == "pyright" and os.path.exists(os.path.join(casa, "pyright-lento")):
        |            time.sleep(2)
        |        if nombre == "ruff" and os.path.exists(os.path.join(casa, "ruff-lento")):
        |            time.sleep(2)
        |        with open(os.path.join(casa, "init-" + nombre + ".json"), "w") as f:
        |            json.dump(p.get("initializationOptions"), f)
        |        jerarquia = (((p.get("capabilities") or {}).get("textDocument") or {}).get("documentSymbol") or {}).get("hierarchicalDocumentSymbolSupport")
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": {"capabilities": {"textDocumentSync": 1, "completionProvider": {}}}})
        |    elif (m == "initialized" and nombre == "pyrefly") or (m in ("initialized", "workspace/didChangeConfiguration") and nombre == "pyright"):
        |        secciones = ["python"] if nombre == "pyrefly" else ["python", "pyright"]  # como el real: «python.analysis» va dentro de «python»
        |        enviar({"jsonrpc": "2.0", "id": "cfg", "method": "workspace/configuration",
        |                "params": {"items": [{"section": s} for s in secciones]}})
        |    elif m is None and msg.get("id") == "cfg":
        |        with open(os.path.join(casa, "config-" + nombre + ".json"), "w") as f:
        |            json.dump(msg.get("result"), f)
        |    elif m == "textDocument/didOpen":
        |        d = p["textDocument"]
        |        textos[d["uri"]] = d["text"]
        |        if "MORIR_PYRIGHT" in d["text"] and nombre == "pyright":
        |            sys.exit(1)
        |        anotar(nombre + " abrir " + d["uri"])
        |        publicar(d["uri"])
        |        if nombre == "pyright" and "GRANDE" in d["text"]:
        |            base = d["uri"].rsplit("/", 1)[0]
        |            for k in range(200):
        |                enviar({"jsonrpc": "2.0", "method": "textDocument/publishDiagnostics", "params": {"uri": base + "/m" + str(k) + ".py", "diagnostics": [
        |                    {"range": {"start": {"line": 1, "character": 0}, "end": {"line": 1, "character": 1}},
        |                     "severity": 1, "source": "Pyright", "code": "reportX", "message": "problema " + str(k)}]}})
        |        if nombre == "pyright" and "PROYECTO" in d["text"]:
        |            # Como Pyright en modo «workspace»: problemas de archivos que no están abiertos.
        |            base = d["uri"].rsplit("/", 1)[0]
        |            for otro in ("/otro.py", "/.venv/lib/python3.13/site-packages/x.py", "/venv/lib/y.py"):
        |                enviar({"jsonrpc": "2.0", "method": "textDocument/publishDiagnostics", "params": {"uri": base + otro, "diagnostics": [
        |                    {"range": {"start": {"line": 0, "character": 0}, "end": {"line": 0, "character": 1}},
        |                     "severity": 1, "source": "Pyright", "code": "reportUndefinedVariable", "message": "en otro archivo"}]}})
        |    elif m == "textDocument/didChange":
        |        uri = p["textDocument"]["uri"]
        |        textos[uri] = p["contentChanges"][-1]["text"]
        |        anotar(nombre + " cambio " + uri.rsplit("/", 1)[-1])
        |        if "MORIR_PYREFLY" in textos[uri] and nombre == "pyrefly":
        |            sys.exit(1)
        |        publicar(uri)
        |    elif m == "${'$'}/cancelRequest":
        |        anotar(nombre + " cancelar")
        |    elif m == "textDocument/codeAction":
        |        anotar(nombre + " codeAction")
        |        ctx, uri = p.get("context") or {}, p["textDocument"]["uri"]
        |        cero = {"start": {"line": 0, "character": 0}, "end": {"line": 0, "character": 0}}
        |        acciones = []
        |        if ctx.get("diagnostics"):
        |            d = ctx["diagnostics"][0]
        |            acciones.append({"title": nombre + " arregla " + str(d.get("code")), "kind": "quickfix", "isPreferred": True,
        |                             "edit": {"changes": {uri: [{"range": d["range"], "newText": "ARREGLADO"}]}}})
        |            acciones.append({"title": "solo un comando", "kind": "quickfix", "command": {"title": "x", "command": "x"}})
        |        for k in ctx.get("only") or []:
        |            if k.startswith("source.organizeImports"):
        |                acciones.append({"title": "Organizar", "kind": "source.organizeImports." + nombre,
        |                                 "edit": {"documentChanges": [{"textDocument": {"uri": uri, "version": 1},
        |                                                               "edits": [{"range": cero, "newText": "# organizado\n"}]}]}})
        |            if k.startswith("source.fixAll"):
        |                acciones.append({"title": "Todo", "kind": "source.fixAll." + nombre,
        |                                 "edit": {"changes": {uri: [{"range": cero, "newText": "# arreglado\n"}]}}})
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": acciones})
        |    elif m == "textDocument/formatting":
        |        anotar(nombre + " formatting")
        |        if "SIN_RESPUESTA" not in textos.get(p["textDocument"]["uri"], ""):
        |            enviar({"jsonrpc": "2.0", "id": msg["id"], "result": [
        |                {"range": {"start": {"line": 0, "character": 0}, "end": {"line": 0, "character": 0}}, "newText": "# formateado\n"}]})
        |    elif m == "textDocument/references":
        |        uri = p["textDocument"]["uri"]
        |        base = uri.rsplit("/", 1)[0]
        |        def rr(l, c): return {"start": {"line": l, "character": c}, "end": {"line": l, "character": c + 1}}
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": [
        |            {"uri": uri, "range": rr(0, 0)}, {"uri": base + "/otro.py", "range": rr(2, 4)},
        |            {"uri": "file:///usr/lib/python3/x.py", "range": rr(1, 1)}]})
        |    elif m == "textDocument/rename":
        |        uri = p["textDocument"]["uri"]
        |        base = uri.rsplit("/", 1)[0]
        |        def re(l, c): return {"range": {"start": {"line": l, "character": c}, "end": {"line": l, "character": c + 1}}, "newText": p["newName"]}
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": {"changes": {uri: [re(0, 0)], base + "/otro.py": [re(2, 4)],
        |            base + "/build/gen.py": [re(1, 1)], base + "/.venv/lib/y.py": [re(1, 1)]}}})
        |    elif m == "workspace/symbol":
        |        base = next(iter(textos)).rsplit("/", 1)[0]
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": [{"name": "saludar", "kind": 12, "containerName": "modulo",
        |            "location": {"uri": base + "/otro.py", "range": {"start": {"line": 4, "character": 4}, "end": {"line": 4, "character": 11}}}}]})
        |    elif m == "workspace/didChangeWatchedFiles":
        |        anotar(nombre + " vigilados " + ",".join(c["uri"].rsplit("/", 1)[-1] for c in p["changes"]))
        |    elif m == "textDocument/signatureHelp":
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": {"signatures": [{"label": "f(a: int, b: str) -> None",
        |                "parameters": [{"label": [2, 8]}, {"label": [10, 16]}], "documentation": "Hace algo"}],
        |                "activeSignature": 0, "activeParameter": 1}})
        |    elif m == "textDocument/hover":
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": {"contents": {"kind": "markdown",
        |                "value": "```python\n(function) f: int\n```\n---\nDocumentación de f"}}})
        |    elif m == "textDocument/definition":
        |        uri, pos = p["textDocument"]["uri"], p["position"]
        |        if "FUERA" in textos.get(uri, "").split("\n")[pos["line"]]:
        |            loc = {"uri": "file:///usr/lib/python3/os.py", "range": {"start": {"line": 10, "character": 4}, "end": {"line": 10, "character": 6}}}
        |        else:
        |            loc = {"uri": uri, "range": {"start": {"line": 0, "character": 4}, "end": {"line": 0, "character": 8}}}
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": [loc]})
        |    elif m == "textDocument/documentSymbol":
        |        uri = p["textDocument"]["uri"]
        |        def r(l, c, n):
        |            return {"start": {"line": l, "character": c}, "end": {"line": l, "character": c + n}}
        |        if not jerarquia and "PLANO" not in textos.get(uri, ""):
        |            res = None  # como Pyrefly: sin la capacidad declarada no contesta nada
        |        elif "PLANO" in textos.get(uri, ""):
        |            res = [{"name": "PLANO", "kind": 13, "location": {"uri": uri, "range": r(2, 0, 5)}}]
        |        else:
        |            res = [{"name": "A", "kind": 5, "range": r(0, 0, 8), "selectionRange": r(0, 6, 1),
        |                    "children": [{"name": "f", "kind": 6, "range": r(1, 4, 10), "selectionRange": r(1, 8, 1)}]},
        |                   {"name": "g", "kind": 12, "range": r(3, 0, 10), "selectionRange": r(3, 4, 1)}]
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": res})
        |    elif m == "textDocument/didClose":
        |        textos.pop(p["textDocument"]["uri"], None)
        |    elif m == "textDocument/completion":
        |        uri, pos = p["textDocument"]["uri"], p["position"]
        |        linea = textos.get(uri, "").split("\n")[pos["line"]][: pos["character"]]
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": {"isIncomplete": False, "items": [
        |            {"label": "visto:" + linea, "kind": 6, "sortText": "b"},
        |            {"label": "print", "kind": 3, "sortText": "a", "detail": "(*values) -> None"},
        |            {"label": "Path", "kind": 7, "sortText": "c", "detail": "from pathlib import Path\n",
        |             "additionalTextEdits": [{"range": {"start": {"line": 0, "character": 0}, "end": {"line": 0, "character": 0}},
        |                                      "newText": "from pathlib import Path\n"}]}]}})
        |    elif "id" in msg and m is not None:
        |        enviar({"jsonrpc": "2.0", "id": msg["id"], "result": None})
        |""".trimMargin()

    /**
     * Prefijo de Termux falso: `pyrefly` y `ruff` lanzan [LSP_FALSO]; así el puente los encuentra
     * por el PATH como en Termux.
     */
    fun lspFalso(home: File, conPyright: Boolean = false): File {
        val prefijo = File(home, "prefijo")
        val bin = File(prefijo, "bin").apply { mkdirs() }
        val guion = File(home, "lsp_falso.py").apply { writeText(LSP_FALSO) }
        File(bin, "pyrefly").apply { writeText("#!/bin/bash\nexec python3 ${guion.path} pyrefly\n"); setExecutable(true) }
        File(bin, "ruff").apply { writeText("#!/bin/bash\nexec python3 ${guion.path} ruff\n"); setExecutable(true) }
        if (conPyright) {
            // Como `uv tool install pyright` + Node de Termux: el puente lanza «node <js> --stdio».
            File(prefijo, "uv-tools/pyright/lib/python3.13/site-packages/pyright/dist").apply { mkdirs() }.let { dist ->
                File(dist, "langserver.index.js").writeText("// pyright de prueba")
                File(dist, "package.json").writeText("""{"version": "1.1.414"}""")
            }
            File(bin, "node").apply { writeText("#!/bin/bash\nexec python3 ${guion.path} pyright\n"); setExecutable(true) }
        }
        File(bin, "bash").let { if (!it.exists()) Files.createSymbolicLink(it.toPath(), File("/bin/bash").toPath()) }
        return prefijo
    }

    fun arrancar(
        token: String = "token-de-prueba",
        conPkgFalso: Double? = null,
        guiones: Map<String, String> = emptyMap(),
        conLspFalso: Boolean = false,
        /** Con [conLspFalso], también un Pyright falso (con su `node` y su carpeta de `uv tool`). */
        conPyright: Boolean = false,
        /** Prefijo de Termux de verdad (con bin/pyrefly, bin/ruff y bin/bash). */
        prefijoReal: File? = null,
        /** Segundos que el puente conserva un servidor de lenguaje tras caerse la conexión. */
        graciaLsp: Double? = null,
        /** Segundos de reposo tras los que el puente se apaga solo. */
        reposo: Double? = null,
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
            *(if (graciaLsp != null) arrayOf("--gracia-lsp", graciaLsp.toString()) else emptyArray()),
            *(if (reposo != null) arrayOf("--reposo", reposo.toString()) else emptyArray()),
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
            val prefijo = lspFalso(home, conPyright)
            pb.environment()["PREFIX"] = prefijo.path
            pb.environment()["UV_TOOL_DIR"] = File(prefijo, "uv-tools").path
            rutas += File(prefijo, "bin").path
        }
        if (prefijoReal != null) {
            pb.environment()["PREFIX"] = prefijoReal.path
            pb.environment()["UV_TOOL_DIR"] = File(prefijoReal, "uv-tools").path
            rutas += File(prefijoReal, "bin").path
        }
        // Sin el LSP falso, que el puente no encuentre un Pyrefly o un Ruff reales del sistema.
        val base = (System.getenv("PATH") ?: "/usr/bin:/bin").split(":").filterNot { File(it, "ruff").exists() || File(it, "node").exists() }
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
