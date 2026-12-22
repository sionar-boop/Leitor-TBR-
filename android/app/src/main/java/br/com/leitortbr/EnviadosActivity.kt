package br.com.leitortbr

import android.app.DatePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import androidx.appcompat.app.AlertDialog
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Tudo o que foi enviado num dia, de todos os celulares, juntado sem repetir.
 * Filtros: dia, distrito e quem bipou. Daqui sai a lista de QR Codes.
 */
class EnviadosActivity : AppCompatActivity() {

    private val TODOS = "Todos"
    private var dia = Nuvem.diaDe(System.currentTimeMillis())
    private var distrito = TODOS
    private var quem = TODOS
    private var todos: List<Bipe> = emptyList()
    private var mostrados: List<Pair<Bipe, Int>> = emptyList() // bipe + quantas vezes foi bipado

    private lateinit var btnDia: MaterialButton
    private lateinit var chipsQuem: ChipGroup
    private lateinit var resumo: TextView
    private lateinit var lista: RecyclerView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra("distrito")?.let { distrito = it }

        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.fundo))
            setPadding(dp(16), dp(16), dp(16), dp(12))
        }
        setContentView(raiz)

        raiz.addView(TextView(this).apply {
            text = "Enviados"; textSize = 26f; setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD)
        })
        raiz.addView(TextView(this).apply {
            text = if (Nuvem.online(this@EnviadosActivity)) "🌐 Juntando os envios de todos os celulares"
            else "📱 Só deste celular (internet ainda não configurada)"
            textSize = 13f; setTextColor(getColor(R.color.apagado))
        })

        btnDia = MaterialButton(this).apply {
            setTextColor(getColor(R.color.verde))
            backgroundTintList = ColorStateList.valueOf(getColor(R.color.lima))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(10) }
            setOnClickListener { escolherDia() }
        }
        // pesquisar um TBR em todo o histórico
        val busca = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        val campo = EditText(this).apply {
            hint = "Pesquisar TBR no histórico"; setSingleLine(); textSize = 16f
            setTextColor(getColor(R.color.texto)); setHintTextColor(getColor(R.color.apagado))
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnEditorActionListener { v, _, _ -> pesquisar(v.text.toString()); true }
        }
        busca.addView(campo)
        busca.addView(MaterialButton(this).apply {
            text = "🔍"; textSize = 18f
            backgroundTintList = ColorStateList.valueOf(getColor(R.color.lima)); setTextColor(getColor(R.color.verde))
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(52)).apply { marginStart = dp(6) }
            setOnClickListener { pesquisar(campo.text.toString()) }
        })
        raiz.addView(busca)

        raiz.addView(btnDia)

        raiz.addView(rotulo("Distrito"))
        raiz.addView(linhaChips(listOf(TODOS) + Distritos.rotas(), distrito) { distrito = it; filtrar() })

        raiz.addView(rotulo("Quem bipou"))
        chipsQuem = ChipGroup(this).apply { isSingleLine = true; isSingleSelection = true; isSelectionRequired = true }
        raiz.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chipsQuem) })

        resumo = TextView(this).apply { textSize = 16f; setTextColor(getColor(R.color.lima)); setPadding(0, dp(10), 0, dp(6)) }
        raiz.addView(resumo)

        lista = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@EnviadosActivity)
            adapter = Adaptador()
            setBackgroundResource(R.drawable.notas_fundo)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        raiz.addView(lista)
        raiz.addView(TextView(this).apply {
            text = "Segure um código para apagar (só no dia do envio)."
            textSize = 12f; setTextColor(getColor(R.color.apagado)); setPadding(0, dp(4), 0, 0)
        })

        val botoes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
        botoes.addView(MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "Copiar tudo"; setTextColor(getColor(R.color.texto))
            layoutParams = LinearLayout.LayoutParams(0, dp(60), 1f).apply { marginEnd = dp(6) }
            setOnClickListener { copiar() }
        })
        botoes.addView(MaterialButton(this).apply {
            text = "▦ Gerar QR Codes"; setTextColor(Color.parseColor("#232F3E")); setTypeface(typeface, Typeface.BOLD)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FF9900"))
            layoutParams = LinearLayout.LayoutParams(0, dp(60), 1f).apply { marginStart = dp(6) }
            setOnClickListener { abrirQr() }
        })
        raiz.addView(botoes)

        carregar()
    }

    private fun rotulo(t: String) = TextView(this).apply {
        text = t; textSize = 13f; setTextColor(getColor(R.color.apagado)); setPadding(0, dp(10), 0, 0)
    }

    private fun linhaChips(nomes: List<String>, marcado: String, aoEscolher: (String) -> Unit): HorizontalScrollView {
        val g = ChipGroup(this).apply { isSingleLine = true; isSingleSelection = true; isSelectionRequired = true }
        preencherChips(g, nomes, marcado, aoEscolher)
        return HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(g) }
    }

    private fun preencherChips(g: ChipGroup, nomes: List<String>, marcado: String, aoEscolher: (String) -> Unit) {
        g.removeAllViews()
        val st = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        nomes.forEach { n ->
            g.addView(Chip(this).apply {
                text = n; isCheckable = true; isChecked = n == marcado
                chipBackgroundColor = ColorStateList(st, intArrayOf(getColor(R.color.lima), getColor(R.color.cartao)))
                setTextColor(ColorStateList(st, intArrayOf(getColor(R.color.verde), getColor(R.color.texto))))
                setOnCheckedChangeListener { _, sim -> if (sim) aoEscolher(n) }
            })
        }
    }

    private fun escolherDia() {
        val c = Calendar.getInstance().apply { time = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dia)!! }
        DatePickerDialog(this, { _, a, m, d ->
            dia = "%04d-%02d-%02d".format(a, m + 1, d); carregar()
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun carregar() {
        val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dia)!!
        btnDia.text = "📅 Dia: " + SimpleDateFormat("dd/MM/yyyy", Locale.US).format(d) +
            if (dia == Nuvem.diaDe(System.currentTimeMillis())) " (hoje)" else ""
        resumo.text = "Carregando…"
        Nuvem.buscar(this, dia) { l, erro ->
            if (l == null) { resumo.text = "Não consegui buscar: ${erro ?: "erro"}"; return@buscar }
            todos = l
            val pessoas = l.map { it.perfil }.distinct().sorted()
            if (quem != TODOS && quem !in pessoas) quem = TODOS
            preencherChips(chipsQuem, listOf(TODOS) + pessoas, quem) { quem = it; filtrar() }
            filtrar()
        }
    }

    /** Aplica os filtros e junta: o mesmo TBR aparece uma vez só (fica o primeiro bipe). */
    private fun filtrar() {
        val f = todos.filter { (distrito == TODOS || it.distrito == distrito) && (quem == TODOS || it.perfil == quem) }
            .sortedBy { it.hora }
        val grupos = f.groupBy { it.tbr }
        mostrados = grupos.values.map { it.first() to it.size }.sortedBy { it.first.hora }
        val repetidos = f.size - mostrados.size
        val hoje = mostrados.count { it.first.hoje }
        resumo.text = "${mostrados.size} códigos" +
            (if (repetidos > 0) " · $repetidos repetidos juntados" else "") +
            (if (hoje > 0) " · $hoje com data de hoje ou vencida" else "")
        lista.adapter?.notifyDataSetChanged()
    }

    private fun quando(b: Bipe) = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(b.hora))

    private fun pesquisar(texto: String) {
        val limpo = texto.uppercase().replace(Regex("\\s"), "")
        val tbr = Tbr.parse(limpo) ?: if (limpo.matches(Regex("\\d{6,13}"))) "TBR$limpo" else null
        if (tbr == null) { resumo.text = "Digite o TBR, ex.: TBR965580137"; return }
        resumo.text = "Pesquisando $tbr…"
        Nuvem.pesquisar(this, tbr) { l, erro ->
            if (l == null) { resumo.text = "Não consegui pesquisar: ${erro ?: "erro"}"; return@pesquisar }
            resumo.text = if (l.isEmpty()) "$tbr não aparece nos últimos 30 dias." else "$tbr: ${l.size} registro(s)."
            val corpo = if (l.isEmpty()) "Não encontrado nos últimos 30 dias."
            else l.joinToString("\n\n") { "📅 ${quando(it)}\n👤 ${it.perfil}\n🗺 Rota: ${it.distrito}" + if (it.hoje) "\n🟡 data da etiqueta hoje/vencida" else "" }
            AlertDialog.Builder(this).setTitle(tbr).setMessage(corpo).setPositiveButton("OK", null).show()
        }
    }

    /** Apagar um enviado: só no mesmo dia em que foi enviado. */
    private fun apagar(b: Bipe) {
        if (b.dia != Nuvem.diaDe(System.currentTimeMillis())) {
            AlertDialog.Builder(this).setMessage("Só dá para apagar no mesmo dia em que foi enviado.\n\n${b.tbr} foi enviado em ${quando(b)}.")
                .setPositiveButton("OK", null).show()
            return
        }
        AlertDialog.Builder(this)
            .setMessage("Apagar ${b.tbr} dos enviados de ${b.distrito}?")
            .setPositiveButton("Apagar") { _, _ ->
                Nuvem.apagar(this, b) { ok, erro ->
                    if (ok) { resumo.text = "Apagado: ${b.tbr}"; carregar() } else resumo.text = "Não consegui apagar: ${erro ?: "erro"}"
                }
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun copiar() {
        if (mostrados.isEmpty()) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("TBR", mostrados.joinToString("\n") { it.first.tbr }))
        resumo.text = "📋 ${mostrados.size} códigos copiados."
    }

    private fun abrirQr() {
        if (mostrados.isEmpty()) { resumo.text = "Nada para gerar com esses filtros."; return }
        startActivity(Intent(this, QrActivity::class.java)
            .putExtra("tbrs", mostrados.map { it.first.tbr }.toTypedArray())
            .putExtra("hojes", mostrados.map { it.first.hoje }.toBooleanArray())
            .putExtra("quem", mostrados.map { it.first.perfil }.toTypedArray()))
    }

    inner class Adaptador : RecyclerView.Adapter<Adaptador.VH>() {
        inner class VH(val t: TextView) : RecyclerView.ViewHolder(t)

        override fun onCreateViewHolder(p: ViewGroup, v: Int) = VH(TextView(p.context).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10)); textSize = 16f
            layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        })

        override fun getItemCount() = mostrados.size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val (b, vezes) = mostrados[pos]
            val hora = SimpleDateFormat("HH:mm", Locale.US).format(Date(b.hora))
            h.t.text = "${pos + 1}.  ${b.tbr}\n      ${b.perfil} · $hora · ${b.distrito}" +
                (if (vezes > 1) " · bipado $vezes×" else "") + (if (b.hoje) " · 📅 data hoje/vencida" else "")
            h.t.setTextColor(if (b.hoje) Color.parseColor("#FFD54F") else getColor(R.color.texto))
            h.t.setOnLongClickListener { apagar(b); true }
        }
    }
}
