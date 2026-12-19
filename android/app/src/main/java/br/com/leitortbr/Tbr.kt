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
}
