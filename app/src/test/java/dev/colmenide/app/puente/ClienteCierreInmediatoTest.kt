package dev.colmenide.app.puente

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.Base64
import kotlin.concurrent.thread

/** Un servidor que acepta el WebSocket y lo cierra enseguida no debe dejar el estado en Conectado. */
class ClienteCierreInmediatoTest {
    @Test fun test_cierre_justo_tras_abrir_queda_desconectado() = runBlocking<Unit> {
        val servidor = ServerSocket(0)
        thread(isDaemon = true) {
            servidor.accept().use { s ->
                val lector = s.getInputStream().bufferedReader()
                var clave = ""
                while (true) {
                    val linea = lector.readLine() ?: break
                    if (linea.isEmpty()) break
                    if (linea.lowercase().startsWith("sec-websocket-key:")) clave = linea.substringAfter(":").trim()
                }
                val aceptar = Base64.getEncoder().encodeToString(
                    MessageDigest.getInstance("SHA-1").digest((clave + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()),
                )
                val salida = s.getOutputStream()
                salida.write(
                    ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                        "Sec-WebSocket-Accept: $aceptar\r\n\r\n").toByteArray(),
                )
                salida.write(byteArrayOf(0x88.toByte(), 0x00)) // trama de cierre
                salida.flush()
            }
        }
        val cliente = ClientePuenteOkHttp(servidor.localPort, "t")
        cliente.conectar()
        withTimeout(5000) { cliente.estado.first { it == EstadoConexion.Desconectado } }
        servidor.close()
    }
}
