package br.com.leitortbr

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

/** Tela de entrada: escolher quem vai bipar. */
class PerfilActivity : AppCompatActivity() {

    private lateinit var caixa: LinearLayout
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        caixa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(48), dp(24), dp(24))
            setBackgroundColor(getColor(R.color.fundo))
        }
        setContentView(caixa)
        montar()
        Atualizacao.verificar(this)
    }

    private fun montar() {
        caixa.removeAllViews()
        caixa.addView(TextView(this).apply {
            text = "Leitor de TBR"; textSize = 30f; setTextColor(getColor(R.color.lima))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        caixa.addView(TextView(this).apply {
            text = "Quem vai bipar?"; textSize = 18f; setTextColor(getColor(R.color.texto))
            setPadding(0, dp(8), 0, dp(24))
        })
        Perfis.nomes(this).forEach { nome ->
            caixa.addView(MaterialButton(this).apply {
                text = nome; textSize = 20f
                setTextColor(getColor(R.color.verde))
                backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.lima))
                cornerRadius = dp(16)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(70)).apply { topMargin = dp(10) }
                setOnClickListener { entrar(nome) }
            })
        }
        caixa.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "✏️ Editar nomes"
            setTextColor(getColor(R.color.texto))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)).apply { topMargin = dp(28) }
            setOnClickListener { editar() }
        })
        caixa.addView(TextView(this).apply {
            text = "versão ${Atualizacao.versaoAtual(this@PerfilActivity)}"
            textSize = 13f; setTextColor(getColor(R.color.apagado)); setPadding(0, dp(16), 0, 0)
        })
    }

    private fun entrar(nome: String) {
        Perfis.escolher(this, nome)
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun editar() {
        val nomes = Perfis.nomes(this)
        val campos = nomes.map { n -> EditText(this).apply { setText(n); setSingleLine() } }
        val lay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0)
            campos.forEach { addView(it) }
        }
        AlertDialog.Builder(this)
            .setTitle("Nomes dos perfis")
            .setView(lay)
            .setPositiveButton("Salvar") { _, _ ->
                val atual = Perfis.atual(this)
                campos.forEachIndexed { i, c ->
                    val antigo = nomes[i]
                    Perfis.salvarNome(this, i, c.text.toString())
                    val novo = Perfis.nomes(this)[i]
                    // a lista de quem trocou de nome continua com ele
                    if (antigo != novo) {
                        val p = getSharedPreferences("leitor", MODE_PRIVATE)
                        p.getString("itens_$antigo", null)?.let { p.edit().putString("itens_$novo", it).remove("itens_$antigo").apply() }
                        if (atual == antigo) Perfis.escolher(this, novo)
                    }
                }
                montar()
            }
            .setNegativeButton("Cancelar", null).show()
    }
}
