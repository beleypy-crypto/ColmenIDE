package dev.colmenide.app.puente

/**
 * El puente estaba listo pero la conexión actual se perdió: hay que volver a conectar.
 * Solo con la app a la vista: en segundo plano el puente puede apagarse solo por reposo y no se le obliga a volver.
 */
fun necesitaReconectar(estado: EstadoPuente, conexion: EstadoConexion, primerPlano: Boolean = true): Boolean =
    primerPlano && estado is EstadoPuente.Listo && conexion != EstadoConexion.Conectado
