package br.com.leitortbr

import android.content.Context

/** Os 4 perfis de quem bipa. Os nomes podem ser editados. */
object Perfis {
    private val padrao = listOf("Guilherme", "Kauan", "Raphael", "Outro")

    private fun p(ctx: Context) = ctx.getSharedPreferences("leitor", Context.MODE_PRIVATE)

    fun nomes(ctx: Context): List<String> = padrao.indices.map { i -> p(ctx).getString("perfil$i", padrao[i])!! }

    fun salvarNome(ctx: Context, i: Int, nome: String) {
        p(ctx).edit().putString("perfil$i", nome.trim().ifEmpty { padrao[i] }).apply()
    }

    /** O primeiro perfil (Guilherme) vê a equipe e cria os avisos de horário. */
    fun ehAdmin(ctx: Context) = atual(ctx) == nomes(ctx)[0]

    fun atual(ctx: Context): String = p(ctx).getString("perfilAtual", null) ?: nomes(ctx)[0]
    fun escolher(ctx: Context, nome: String) { p(ctx).edit().putString("perfilAtual", nome).apply() }
}
