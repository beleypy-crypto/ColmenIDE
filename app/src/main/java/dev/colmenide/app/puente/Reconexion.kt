package dev.colmenide.app.puente

/** El puente estaba listo pero la conexión actual se perdió: hay que volver a conectar. */
fun necesitaReconectar(estado: EstadoPuente, conexion: EstadoConexion): Boolean =
    estado is EstadoPuente.Listo && conexion != EstadoConexion.Conectado
