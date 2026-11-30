package dev.colmenide.app.agente

/** «850», «8,5k», «128k», «1M»: tokens en poco espacio. */
fun tokensCortos(n: Int): String = when {
    n < 1_000 -> n.toString()
    n < 10_000 -> "${n / 1000},${(n % 1000) / 100}k".replace(",0k", "k")
    n < 1_000_000 -> "${n / 1000}k"
    else -> "${n / 1_000_000},${(n % 1_000_000) / 100_000}M".replace(",0M", "M")
}

/** Las etiquetas pequeñas de un modelo en la lista: lo que sabe hacer. */
fun etiquetasModelo(m: ModeloIA): List<String> = buildList {
    if (m.razonamiento) add("razona")
    if (m.herramientas == true) add("herramientas")
    m.contexto?.let { add(tokensCortos(it)) }
}

/** Texto corto de lo que quedó sin enviar y por qué, para el aviso de confirmación. */
fun lineaOmitido(o: Omitido): String = "${o.ruta}: ${o.motivo.texto}"
