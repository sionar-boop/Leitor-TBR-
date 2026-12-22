package br.com.leitortbr

import java.text.Normalizer

/** Distritos de entrega e como reconhecer cada um pela etiqueta (CEP ou nome da cidade). */
object Distritos {

    data class Distrito(val nome: String, val ceps: List<LongRange>, val nomes: List<String>)

    val lista = listOf(
        Distrito("Itajubá", listOf(37500000L..37507999L), listOf("itajuba")),
        Distrito("São Lourenço", listOf(37470000L..37471999L), listOf("sao lourenco", "saolourenco")),
        Distrito("Caxambu e Baependi", listOf(37440000L..37442999L, 37443000L..37444999L), listOf("caxambu", "baependi")),
        Distrito("Brazópolis", listOf(37530000L..37535999L), listOf("brazopolis", "brasopolis")),
        Distrito("Carmo de Minas", listOf(37472000L..37473999L), listOf("carmo de minas", "carmodeminas")),
    )

    const val OUTRA = "Outra cidade"
    const val DEVOLUCAO = "Devoluções"

    /** Rotas que aparecem nos botões: os distritos e, por último, as devoluções. */
    fun rotas(): List<String> = lista.map { it.nome } + DEVOLUCAO

    private val rxCep = Regex("""(?<!\d)(3\d{4})[-.\s]?(\d{3})(?!\d)""")

    private fun semAcento(s: String) =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()

    /** Pelo CEP: devolve o nome do distrito, OUTRA (CEP de outra cidade) ou null (nenhum CEP). */
    fun porCep(texto: String): String? {
        var achouCep = false
        for (m in rxCep.findAll(texto)) {
            val n = (m.groupValues[1] + m.groupValues[2]).toLong()
            if (n !in 30000000L..39999999L) continue
            achouCep = true
            lista.firstOrNull { d -> d.ceps.any { n in it } }?.let { return it.nome }
        }
        return if (achouCep) OUTRA else null
    }

    /** Pelo nome escrito da cidade. */
    fun porNome(texto: String): String? {
        val t = semAcento(texto)
        return lista.firstOrNull { d -> d.nomes.any { t.contains(it) } }?.nome
    }

    /** Junta as duas formas: o nome escrito vale mais que um CEP duvidoso. */
    fun identificar(linhas: List<String>): String? {
        val tudo = linhas.joinToString("\n")
        val nome = porNome(tudo)
        // ignora números do TBR e do pedido ao procurar o CEP
        val semTbr = linhas.filterNot { Tbr.parse(it) != null || it.contains("order", true) }.joinToString("\n")
        val cep = porCep(semTbr)
        return when {
            nome != null -> nome
            cep != null -> cep
            else -> null
        }
    }
}
