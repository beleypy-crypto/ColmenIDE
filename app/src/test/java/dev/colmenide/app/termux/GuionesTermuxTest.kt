package dev.colmenide.app.termux

import dev.colmenide.app.PuenteDePrueba
import dev.colmenide.app.PuenteDePrueba.bash
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.Socket
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission

class GuionesTermuxTest {
    private lateinit var home: File
    private var puente: Process? = null

    @Before fun preparar() { home = Files.createTempDirectory("home").toFile() }

    @After fun limpiar() {
        puente?.destroyForcibly()
        home.deleteRecursively()
    }

    @Test fun test_instalar_con_token_y_pyz_reales() {
        val token = "a\"b\$(rm -rf x)`c"
        val pyz = PuenteDePrueba.pyz.readBytes()
        val (codigo, salida) = bash(GuionesTermux.instalarPuente("0.1.0"), home, GuionesTermux.entradaInstalar(token, pyz))
        assertEquals(salida, 0, codigo)
        assertTrue(salida, salida.contains("listo"))
        val dir = File(home, ".puente")
        assertEquals(token, File(dir, "token").readText().trimEnd('\n'))
        assertEquals(
            setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
            Files.getPosixFilePermissions(File(dir, "token").toPath()),
        )
        assertArrayEquals(pyz, File(dir, "puente.pyz").readBytes())
        assertEquals("0.1.0", File(dir, "version").readText().trim())
    }

    @Test fun test_instalar_es_idempotente() {
        val pyz = PuenteDePrueba.pyz.readBytes()
        repeat(2) {
            val (codigo, salida) = bash(GuionesTermux.instalarPuente("0.1.0"), home, GuionesTermux.entradaInstalar("abc123", pyz))
            assertEquals(salida, 0, codigo)
        }
        val nombres = File(home, ".puente").list()!!.toSet()
        assertEquals(setOf("token", "puente.pyz", "version"), nombres)
    }

    @Test fun test_arrancar_y_detener_puente_real() {
        val puerto = PuenteDePrueba.puertoLibre()
        bash(GuionesTermux.instalarPuente("0.1.0"), home, GuionesTermux.entradaInstalar("tok", PuenteDePrueba.pyz.readBytes()))
        val pb = ProcessBuilder(listOf("bash") + GuionesTermux.arrancarPuente(puerto)).directory(home)
        pb.environment()["HOME"] = home.path
        puente = pb.start()
        assertTrue("el puente no abrió el puerto", esperarPuerto(puerto, abierto = true))
        val (codigo, _) = bash(GuionesTermux.detenerPuente(), home)
        assertEquals(0, codigo)
        // detener espera a que el puente termine: al volver, el proceso ya no existe.
        val vivo = (1..20).any { puente!!.isAlive.also { if (it) Thread.sleep(10) } } && puente!!.isAlive
        assertFalse("el puente seguía vivo al volver detener", vivo)
        assertTrue("el puerto sigue abierto", esperarPuerto(puerto, abierto = false))
        assertTrue(File(home, ".puente/puente.log").exists())
    }

    @Test fun test_el_puente_arrancado_con_reposo_se_apaga_solo() {
        val puerto = PuenteDePrueba.puertoLibre()
        bash(GuionesTermux.instalarPuente("0.1.0"), home, GuionesTermux.entradaInstalar("tok", PuenteDePrueba.pyz.readBytes()))
        val pb = ProcessBuilder(listOf("bash") + GuionesTermux.arrancarPuente(puerto, reposo = 1)).directory(home)
        pb.environment()["HOME"] = home.path
        puente = pb.start()
        assertTrue("el puente no abrió el puerto", esperarPuerto(puerto, abierto = true))
        assertTrue("el puente no se apagó solo", puente!!.waitFor(15, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(0, puente!!.exitValue())
    }

    @Test fun test_version_no_se_inyecta_en_el_guion() {
        bash(GuionesTermux.instalarPuente("1; touch pwned"), home, GuionesTermux.entradaInstalar("t", byteArrayOf(1, 2, 3)))
        assertFalse(File(home, "pwned").exists())
        assertEquals("1; touch pwned", File(home, ".puente/version").readText().trim())
    }

    @Test fun test_paquetes_base_sin_preguntas() {
        // pkg y dpkg falsos que anotan sus argumentos y si la entrada estándar está abierta.
        val bin = File(home, "bin").apply { mkdirs() }
        val anotar = "#!/bin/bash\nif read -t 1 x; then echo \"\${0##*/} STDIN_ABIERTA\" >> \$HOME/llamadas; fi\n" +
            "echo \"\${0##*/} \$*\" >> \$HOME/llamadas\n"
        listOf("pkg", "dpkg").forEach { File(bin, it).apply { writeText(anotar); setExecutable(true) } }
        val pb = ProcessBuilder(listOf("/bin/bash") + GuionesTermux.instalarPaquetesBase()).directory(home).redirectErrorStream(true)
        pb.environment()["HOME"] = home.path
        pb.environment()["PATH"] = bin.path
        val proceso = pb.start()
        proceso.outputStream.close()
        proceso.inputStream.readBytes()
        assertEquals(0, proceso.waitFor())
        val llamadas = File(home, "llamadas").readLines()
        assertFalse(llamadas.joinToString("\n"), llamadas.any { it.contains("STDIN_ABIERTA") })
        val pkg = llamadas.filter { it.startsWith("pkg ") }
        assertTrue(llamadas.joinToString("\n"), pkg.any { it.contains("install") && it.contains("python uv git") })
        pkg.forEach { assertTrue(it, it.contains("-y") && it.contains("--force-confdef") && it.contains("--force-confold")) }
        assertTrue(llamadas.any { it.startsWith("dpkg --configure -a") })
    }

    @Test fun test_paquetes_base_no_reinstala_si_ya_estan() {
        val bin = File(home, "bin").apply { mkdirs() }
        listOf("python3", "uv", "git").forEach { File(bin, it).apply { writeText("#!/bin/bash\n"); setExecutable(true) } }
        File(bin, "pkg").apply { writeText("#!/bin/bash\necho pkg >> \$HOME/llamadas\n"); setExecutable(true) }
        val pb = ProcessBuilder(listOf("/bin/bash") + GuionesTermux.instalarPaquetesBase()).directory(home)
        pb.environment()["HOME"] = home.path
        pb.environment()["PATH"] = bin.path
        assertEquals(0, pb.start().waitFor())
        assertFalse(File(home, "llamadas").exists())
    }

    @Test fun test_detener_no_mata_un_proceso_ajeno_con_el_pid_guardado() {
        val ajeno = ProcessBuilder("sleep", "30").start()
        try {
            File(home, ".puente").mkdirs()
            val pid = Process::class.java.getMethod("pid").invoke(ajeno) as Long
            File(home, ".puente/puente.pid").writeText("$pid\n")
            bash(GuionesTermux.detenerPuente(), home)
            assertTrue("detener mató un proceso que no era el puente", ajeno.isAlive)
        } finally {
            ajeno.destroyForcibly()
        }
    }

    @Test fun test_leer_registro_pasa_las_lineas_como_argumento() {
        File(home, ".puente").mkdirs()
        File(home, ".puente/puente.log").writeText((1..10).joinToString("\n") { "linea $it" } + "\n")
        val (codigo, salida) = bash(GuionesTermux.leerRegistroPuente(3), home)
        assertEquals(0, codigo)
        assertEquals("linea 8\nlinea 9\nlinea 10\n", salida)
    }

    private fun esperarPuerto(puerto: Int, abierto: Boolean): Boolean {
        repeat(100) {
            val esta = runCatching { Socket("127.0.0.1", puerto).close() }.isSuccess
            if (esta == abierto) return true
            Thread.sleep(100)
        }
        return false
    }
}
