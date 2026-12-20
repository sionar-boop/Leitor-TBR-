package br.com.leitortbr

import java.util.Calendar

/** Data impressa na etiqueta (caixinha ao lado do peso, formato mês/dia, ex.: 12/19). */
object DataEtiqueta {
    private val rx = Regex("""(?<![\d/])(\d{1,2})\s?/\s?(\d{1,2})(?![\d/])""")

    /** Devolve "MM/DD" ou null. */
    fun ler(linhas: List<String>): String? {
        for (l in linhas) {
            if (Tbr.parse(l) != null) continue
            for (m in rx.findAll(l)) {
                val mes = m.groupValues[1].toInt()
                val dia = m.groupValues[2].toInt()
                if (mes in 1..12 && dia in 1..31) return "%02d/%02d".format(mes, dia)
            }
        }
        return null
    }

    fun hoje(): String {
        val c = Calendar.getInstance()
        return "%02d/%02d".format(c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    fun ehHoje(md: String?) = md != null && md == hoje()
}
