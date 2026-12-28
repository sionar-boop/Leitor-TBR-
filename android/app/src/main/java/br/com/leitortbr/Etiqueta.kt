package br.com.leitortbr

import java.util.Calendar

/** Data impressa na etiqueta (caixinha ao lado do peso, formato mês/dia, ex.: 12/19). */
object DataEtiqueta {
    private val rx = Regex("""(?<![\d/])(\d{1,2})\s?/\s?(\d{1,2})(?![\d/])""")

    /**
     * Devolve "MM/DD" ou null. Para não ler errado:
     *  - dá preferência à linha do peso ("0.2 KG  12/24"), onde a data fica;
     *  - só aceita datas perto de hoje (até 21 dias atrás ou 10 dias à frente);
     *  - se aparecerem duas datas diferentes possíveis, não arrisca.
     */
    fun ler(linhas: List<String>): String? {
        val doPeso = mutableListOf<String>()
        val outras = mutableListOf<String>()
        for (l in linhas) {
            if (Tbr.parse(l) != null || l.contains("order", true)) continue
            for (m in rx.findAll(l)) {
                val mes = m.groupValues[1].toInt()
                val dia = m.groupValues[2].toInt()
                if (mes !in 1..12 || dia !in 1..31) continue
                val md = "%02d/%02d".format(mes, dia)
                if (!plausivel(md)) continue
                if (l.contains("KG", true) || l.trim().matches(Regex("""\d{1,2}\s?/\s?\d{1,2}"""))) doPeso.add(md) else outras.add(md)
            }
        }
        val l = (if (doPeso.isNotEmpty()) doPeso else outras).distinct()
        return if (l.size == 1) l[0] else null
    }

    /** Diferença em dias entre a data da etiqueta e hoje (considera a virada do ano). */
    fun diasDeHoje(md: String): Int {
        val (mes, dia) = md.split("/").map { it.toInt() }
        val hoje = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        var melhor = Int.MAX_VALUE
        for (anoDelta in -1..1) {
            val c = (hoje.clone() as Calendar).apply { add(Calendar.YEAR, anoDelta); set(Calendar.MONTH, mes - 1); set(Calendar.DAY_OF_MONTH, dia) }
            val d = ((c.timeInMillis - hoje.timeInMillis) / 86_400_000L).toInt()
            if (kotlin.math.abs(d) < kotlin.math.abs(melhor)) melhor = d
        }
        return melhor
    }

    fun plausivel(md: String) = diasDeHoje(md) in -21..10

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
