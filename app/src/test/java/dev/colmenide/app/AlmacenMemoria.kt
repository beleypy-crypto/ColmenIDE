package dev.colmenide.app

class AlmacenMemoria : Almacen {
    private val valores = mutableMapOf<String, String>()
    override fun leer(clave: String): String? = valores[clave]
    override fun escribir(clave: String, valor: String?) {
        if (valor == null) valores.remove(clave) else valores[clave] = valor
    }
}
