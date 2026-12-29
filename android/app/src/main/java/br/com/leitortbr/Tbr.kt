package br.com.leitortbr

/** Acha um código TBR (ex.: TBR965580137) dentro de um texto qualquer. */
object Tbr {
    private val rx = Regex("""T[B8]R[/\\|.\-]?(\d{9,13})""")

    fun parse(texto: String?): String? {
        if (texto.isNullOrBlank()) return null
        val limpo = texto.uppercase().replace(Regex("\\s"), "")
        val m = rx.find(limpo) ?: return null
        return "TBR" + m.groupValues[1]
    }

    private val rxLista = Regex("""T\s?B\s?R\s?[/\-]?\s?(\d{9,13})(?!\d)""", RegexOption.IGNORE_CASE)

    /** Todos os TBR de um texto, na ordem em que aparecem, sem repetir. */
    fun todos(texto: String?): List<String> {
        if (texto.isNullOrBlank()) return emptyList()
        return rxLista.findAll(texto).map { "TBR" + it.groupValues[1] }.distinct().toList()
    }
}
