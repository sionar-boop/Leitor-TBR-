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

    /**
     * true se a data da etiqueta é o dia do bipe ou um dia que já passou.
     * A etiqueta não tem ano: uma data mais de 60 dias "no futuro" é do ano anterior (ex.: 12/30 lida em janeiro).
     */
    fun hojeOuPassou(md: String?, bipeMs: Long): Boolean {
        if (md == null) return false
        val (mes, dia) = md.split("/").map { it.toInt() }
        val ref = Calendar.getInstance().apply { timeInMillis = bipeMs }
        val zerar = { c: Calendar -> c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0) }
        zerar(ref)
        val et = Calendar.getInstance().apply { timeInMillis = bipeMs; set(Calendar.MONTH, mes - 1); set(Calendar.DAY_OF_MONTH, dia) }
        zerar(et)
        if (et.timeInMillis - ref.timeInMillis > 60L * 24 * 60 * 60 * 1000) et.add(Calendar.YEAR, -1)
        return et.timeInMillis <= ref.timeInMillis
    }
}
