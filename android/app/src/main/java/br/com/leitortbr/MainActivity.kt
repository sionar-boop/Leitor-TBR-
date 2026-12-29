package br.com.leitortbr

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    /** Um código lido. cidadeLida = o que estava na etiqueta; pendente = cidade não bate, falta verificar. */
    data class Item(val codigo: String, val distrito: String, val cidadeLida: String?, var pendente: Boolean,
                    val data: String? = null, val hora: Long = System.currentTimeMillis(),
                    val fonte: Int = 0) { // 3 quadrado, 2 código de barras, 1 texto, 0 desconhecido
        val porTexto get() = fonte == 1
        val origem get() = when (fonte) { 3 -> "quadrado"; 2 -> "código de barras"; 1 -> "texto"; 4 -> "colado"; 5 -> "QR da lista"; else -> null }
        /** amarelo: data da etiqueta é a do dia do bipe ou já passou */
        val hoje get() = DataEtiqueta.hojeOuPassou(data, hora)
        val doDia get() = data != null && DataEtiqueta.ehHoje(data) && Nuvem.diaDe(hora) == Nuvem.diaDe(System.currentTimeMillis())
    }

    private val itens = mutableListOf<Item>()
    private lateinit var perfil: String
    private var distrito = Distritos.lista.first().nome

    private lateinit var msg: TextView
    private lateinit var titulo: TextView
    private lateinit var contador: TextView
    private lateinit var totalTopo: TextView
    private lateinit var chips: ChipGroup
    private lateinit var adaptador: Adaptador
    private var tom: ToneGenerator? = null
    private val prefs by lazy { getSharedPreferences("leitor", Context.MODE_PRIVATE) }

    private val lerLista = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val l = r.data?.getStringArrayExtra("lista")
        if (r.resultCode == RESULT_OK && l != null) confirmarLista(l.toList(), r.data?.getIntExtra("fonte", 1) ?: 1)
    }

    private val ler = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val codigo = r.data?.getStringExtra("tbr")
        if (r.resultCode == RESULT_OK && codigo != null) receber(codigo, r.data?.getStringExtra("cidade"), r.data?.getStringExtra("data"), r.data?.getIntExtra("fonte", 0) ?: 0)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        msg = findViewById(R.id.msg)
        titulo = findViewById(R.id.titulo)
        contador = findViewById(R.id.contador)
        totalTopo = findViewById(R.id.totalTopo)
        chips = findViewById(R.id.distritos)

        perfil = Perfis.atual(this)
        findViewById<TextView>(R.id.perfil).apply {
            text = "👤 $perfil  ·  trocar"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, PerfilActivity::class.java).putExtra("trocar", true))
                finish()
            }
        }
        carregar()
        Nuvem.limparAntigos(this)
        Leitores.aquecer(this)
        Atualizacao.verificar(this)
        Ponto.replanejar(this)
        Equipe.ligarSincronizacao(this)
        Equipe.buscarAvisos(this) { _, _ -> }
        try { tom = ToneGenerator(AudioManager.STREAM_MUSIC, 100) } catch (_: Exception) {}

        // botões de distrito
        Distritos.rotas().forEach { nomeRota ->
            val c = Chip(this).apply {
                id = View.generateViewId()
                tag = nomeRota
                isCheckable = true
                textSize = 15f
                isChecked = nomeRota == distrito
                val st = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                chipBackgroundColor = ColorStateList(st, intArrayOf(getColor(R.color.lima), getColor(R.color.cartao)))
                setTextColor(ColorStateList(st, intArrayOf(getColor(R.color.verde), getColor(R.color.texto))))
                checkedIconTint = ColorStateList.valueOf(getColor(R.color.verde))
                isCheckedIconVisible = true
                setOnCheckedChangeListener { _, marcado ->
                    if (marcado) { distrito = nomeRota; prefs.edit().putString("distrito", distrito).apply(); atualizar() }
                }
            }
            chips.addView(c)
        }

        adaptador = Adaptador()
        findViewById<RecyclerView>(R.id.lista).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = adaptador
        }

        findViewById<MaterialButton>(R.id.btnLer).setOnClickListener { abrirLeitor() }
        findViewById<MaterialButton>(R.id.btnCopiar).setOnClickListener { copiar() }
        findViewById<MaterialButton>(R.id.btnEnviar).setOnClickListener { enviar() }
        findViewById<MaterialButton>(R.id.btnTexto).setOnClickListener {
            AlertDialog.Builder(this).setTitle("Ler texto / lista")
                .setItems(arrayOf("🔤 Ler 1 etiqueta pelo número escrito", "🖥 Ler lista da tela (computador)", "📋 Colar lista de TBR")) { _, i ->
                    when (i) {
                        0 -> abrirLeitor(soTexto = true)
                        1 -> lerLista.launch(Intent(this, ListaActivity::class.java))
                        2 -> colar()
                    }
                }.show()
        }
        findViewById<MaterialButton>(R.id.btnPonto).setOnClickListener { startActivity(Intent(this, PontoActivity::class.java)) }
        findViewById<MaterialButton>(R.id.btnQr).setOnClickListener {
            val l = doDistrito()
            if (l.isEmpty()) { msg.text = "A lista de $distrito está vazia."; return@setOnClickListener }
            // QR direto da lista do bipador: não vai para Enviados
            startActivity(Intent(this, QrActivity::class.java)
                .putExtra("tbrs", l.map { it.codigo }.toTypedArray())
                .putExtra("hojes", l.map { it.hoje }.toBooleanArray())
                .putExtra("quem", l.map { perfil }.toTypedArray()))
        }
        findViewById<MaterialButton>(R.id.btnEnviados).setOnClickListener {
            startActivity(Intent(this, EnviadosActivity::class.java).putExtra("distrito", distrito))
        }
        findViewById<MaterialButton>(R.id.btnDesfazer).setOnClickListener {
            val ultimo = itens.lastOrNull { it.distrito == distrito } ?: return@setOnClickListener
            itens.remove(ultimo); salvar(); atualizar()
            msg.text = "Apagado: ${ultimo.codigo}"
        }
        findViewById<MaterialButton>(R.id.btnLimpar).setOnClickListener {
            if (itens.none { it.distrito == distrito }) return@setOnClickListener
            AlertDialog.Builder(this)
                .setMessage("Apagar todos os códigos de $distrito?")
                .setPositiveButton("Sim, apagar") { _, _ ->
                    itens.removeAll { it.distrito == distrito }; salvar(); atualizar()
                    msg.text = "$distrito limpo."
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        atualizar()
    }

    private var abrindo = false
    private fun abrirLeitor(soTexto: Boolean = false) {
        if (abrindo) return
        abrindo = true
        ler.launch(Intent(this, ScanActivity::class.java).putExtra("total", doDistrito().size).putExtra("distrito", distrito)
            .putExtra("soTexto", soTexto))
    }

    override fun onResume() { super.onResume(); abrindo = false }

    // botão de volume também abre o leitor
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event?.repeatCount == 0) abrirLeitor()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun doDistrito() = itens.filter { it.distrito == distrito }

    private fun receber(codigo: String, cidadeLida: String?, data: String?, fonte: Int) {
        itens.firstOrNull { it.codigo == codigo }?.let {
            som(Som.REPETIDO)
            msg.text = "⚠️ $codigo já foi bipado (${it.distrito})."
            return
        }
        val errado = distrito != Distritos.DEVOLUCAO && cidadeLida != null && cidadeLida != distrito
        val porTexto = fonte == 1 // só o número escrito foi lido: menos confiável
        val novo = Item(codigo, distrito, cidadeLida, errado || porTexto, data, fonte = fonte)
        itens.add(novo)
        salvar(); atualizar()
        when {
            porTexto -> {
                som(Som.ERRADO)
                msg.text = "❗ $codigo foi lido só pelo texto (sem quadrado nem código de barras). Confira: ✕ apaga, ✓ mantém."
            }
            errado -> {
                som(Som.ERRADO)
                msg.text = "❗ $codigo é de $cidadeLida, não de $distrito. Confira: ✕ apaga, ✓ mantém."
            }
            novo.hoje -> {
                som(Som.HOJE)
                msg.text = if (novo.doDia) "🟡 $codigo é com data de HOJE ($data)." else "🟡 $codigo é com data que já passou ($data)."
            }
            else -> {
                som(Som.OK)
                msg.text = if (cidadeLida == null) "✅ $codigo adicionado (cidade não lida)." else "✅ $codigo adicionado."
            }
        }
    }

    /** Pega só os TBR do texto copiado, na ordem, sem repetir. */
    private fun colar() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val txt = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        val l = Tbr.todos(txt)
        if (l.isEmpty()) {
            msg.text = if (txt.isNullOrBlank()) "Nada copiado. Copie o texto com os TBR e tente de novo." else "Não achei nenhum TBR no texto copiado."
            return
        }
        confirmarLista(l, 4)
    }

    /** Mostra os TBR encontrados e adiciona todos, na ordem, ao distrito atual. */
    private fun confirmarLista(l: List<String>, fonte: Int) {
        val ja = l.filter { c -> itens.any { it.codigo == c } }
        val novos = l - ja.toSet()
        val origem = when (fonte) { 4 -> "do texto colado"; 5 -> "do QR da lista"; else -> "da tela (texto — vão em vermelho para conferir)" }
        val corpo = "${l.size} TBR encontrados $origem:\n\n" +
            l.mapIndexed { i, c -> "${i + 1}. $c" + if (c in ja) "  (já está na lista)" else "" }.joinToString("\n")
        AlertDialog.Builder(this).setTitle("Adicionar em $distrito?").setMessage(corpo)
            .setPositiveButton("Adicionar ${novos.size}") { _, _ ->
                val pendente = fonte == 1
                novos.forEach { itens.add(Item(it, distrito, null, pendente, null, fonte = fonte)) }
                salvar(); atualizar()
                som(if (pendente) Som.ERRADO else Som.OK)
                msg.text = "✅ ${novos.size} TBR adicionados em $distrito" +
                    (if (ja.isNotEmpty()) " · ${ja.size} já estavam" else "") +
                    (if (pendente) " · confira os vermelhos (✕/✓)" else "")
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun enviar() {
        val l = doDistrito()
        val prontos = l.filter { !it.pendente }
        if (prontos.isEmpty()) {
            msg.text = if (l.isEmpty()) "Nada para enviar em $distrito." else "Verifique os códigos em vermelho antes de enviar."
            return
        }
        AlertDialog.Builder(this)
            .setMessage("Enviar ${prontos.size} códigos de $distrito como $perfil?")
            .setPositiveButton("Enviar") { _, _ ->
                msg.text = "Enviando…"
                val bipes = prontos.map { Bipe(it.codigo, it.distrito, Nuvem.diaDe(it.hora), it.hora, perfil, it.hoje) }
                Nuvem.enviar(this, bipes) { ok, erro ->
                    if (ok) {
                        itens.removeAll(prontos.toSet()); salvar(); atualizar()
                        msg.text = "📤 ${prontos.size} códigos enviados. Veja em Enviados."
                    } else msg.text = "Não consegui enviar: ${erro ?: "erro"}. Tente de novo."
                }
            }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun copiar() {
        val l = doDistrito()
        val prontos = l.filter { !it.pendente }
        if (prontos.isEmpty()) {
            msg.text = if (l.isEmpty()) "A lista de $distrito está vazia." else "Verifique os códigos em vermelho antes de copiar."
            return
        }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("TBR", prontos.joinToString("\n") { it.codigo }))
        val faltam = l.size - prontos.size
        msg.text = "📋 ${prontos.size} códigos de $distrito copiados." +
            if (faltam > 0) " $faltam em vermelho ficaram de fora até você verificar." else ""
    }

    private fun atualizar() {
        titulo.text = distrito
        val l = doDistrito()
        val pend = l.count { it.pendente }
        totalTopo.text = "${l.size} TBR"
        contador.text = (if (l.size == 1) "1 código" else "${l.size} códigos") + if (pend > 0) " · $pend p/ verificar" else ""
        for (i in 0 until chips.childCount) {
            val c = chips.getChildAt(i) as Chip
            val nome = c.tag as String
            val n = itens.count { it.distrito == nome }
            val rot = if (nome == Distritos.DEVOLUCAO) "↩ $nome" else nome
            c.text = if (n > 0) "$rot ($n)" else rot
        }
        if (::adaptador.isInitialized) adaptador.notifyDataSetChanged()
    }

    // ---- sons ----
    enum class Som { OK, ERRADO, REPETIDO, HOJE }

    @Suppress("DEPRECATION")
    private fun som(s: Som) {
        try {
            when (s) {
                Som.OK -> tom?.startTone(ToneGenerator.TONE_PROP_BEEP, 200)
                Som.ERRADO -> { // três bipes graves de alerta
                    tom?.startTone(ToneGenerator.TONE_SUP_ERROR, 900)
                }
                Som.REPETIDO -> { // dois bipes curtos
                    tom?.startTone(ToneGenerator.TONE_PROP_BEEP2, 300)
                }
                Som.HOJE -> { // bipe longo
                    tom?.startTone(ToneGenerator.TONE_DTMF_D, 900)
                }
            }
        } catch (_: Exception) {}
        try {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31)
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            else getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            val efeito = when (s) {
                Som.OK -> VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE)
                Som.ERRADO -> VibrationEffect.createWaveform(longArrayOf(0, 300, 120, 300, 120, 300), -1)
                Som.REPETIDO -> VibrationEffect.createWaveform(longArrayOf(0, 100, 100, 100), -1)
                Som.HOJE -> VibrationEffect.createOneShot(700, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            v.vibrate(efeito)
        } catch (_: Exception) {}
    }

    // ---- guardar no celular ----
    private fun salvar() {
        val a = JSONArray()
        itens.forEach {
            a.put(JSONObject().put("c", it.codigo).put("d", it.distrito).put("l", it.cidadeLida ?: JSONObject.NULL)
                .put("p", it.pendente).put("dt", it.data ?: JSONObject.NULL).put("h", it.hora).put("f", it.fonte))
        }
        prefs.edit().putString("itens_$perfil", a.toString()).apply()
    }

    private fun carregar() {
        distrito = prefs.getString("distrito", null)?.takeIf { n -> n in Distritos.rotas() } ?: distrito
        var txt = prefs.getString("itens_$perfil", null)
        if (txt == null && prefs.contains("itens")) { // lista antiga, de antes dos perfis
            txt = prefs.getString("itens", null); prefs.edit().remove("itens").apply()
        }
        if (txt != null) {
            val a = JSONArray(txt)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                itens.add(Item(o.getString("c"), o.getString("d"), if (o.isNull("l")) null else o.getString("l"), o.optBoolean("p"),
                    if (o.isNull("dt") || !o.has("dt")) null else o.getString("dt"), o.optLong("h", System.currentTimeMillis()), o.optInt("f", 0)))
            }
        } else {
            // lista da versão anterior (sem distritos) vai para o distrito atual
            prefs.getString("lista", "")!!.lines().map { it.trim() }.filter { it.isNotEmpty() }
                .forEach { itens.add(Item(it, distrito, null, false)) }
            prefs.edit().remove("lista").apply()
            salvar()
        }
    }

    // ---- lista na tela ----
    inner class Adaptador : RecyclerView.Adapter<Adaptador.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val linha: View = v.findViewById(R.id.linha)
            val num: TextView = v.findViewById(R.id.num)
            val codigo: TextView = v.findViewById(R.id.codigo)
            val info: TextView = v.findViewById(R.id.info)
            val x: MaterialButton = v.findViewById(R.id.btnX)
            val ok: MaterialButton = v.findViewById(R.id.btnV)
        }

        override fun onCreateViewHolder(p: ViewGroup, t: Int) =
            VH(LayoutInflater.from(p.context).inflate(R.layout.item_codigo, p, false))

        override fun getItemCount() = doDistrito().size

        override fun onBindViewHolder(h: VH, pos: Int) {
            val it = doDistrito()[pos]
            h.num.text = "${pos + 1}."
            h.codigo.text = it.codigo
            h.codigo.setTextColor(when {
                it.pendente -> Color.parseColor("#FF5252")
                it.hoje -> Color.parseColor("#FFD54F")
                else -> getColor(R.color.texto)
            })
            h.linha.setBackgroundColor(if (it.pendente) Color.parseColor("#3A1414") else Color.TRANSPARENT)
            val info = when {
                it.pendente && it.porTexto -> "lido pelo texto — confira o número" +
                    if (it.cidadeLida != null && it.cidadeLida != it.distrito) " · etiqueta: ${it.cidadeLida}" else ""
                it.pendente -> "Etiqueta: ${it.cidadeLida} — confira"
                it.cidadeLida != null && it.cidadeLida != it.distrito -> "Etiqueta: ${it.cidadeLida} — mantido"
                it.hoje -> if (it.doDia) "📅 data de hoje (${it.data})" else "📅 data já passou (${it.data})"
                it.cidadeLida == null -> "cidade não lida"
                else -> null
            }
            val texto = listOfNotNull(info, it.origem?.let { o -> "lido: $o" }).joinToString(" · ").ifEmpty { null }
            h.info.visibility = if (texto == null) View.GONE else View.VISIBLE
            h.info.text = texto
            h.x.visibility = if (it.pendente) View.VISIBLE else View.GONE
            h.ok.visibility = if (it.pendente) View.VISIBLE else View.GONE
            h.x.setOnClickListener { _ ->
                itens.remove(it); salvar(); atualizar(); msg.text = "Apagado: ${it.codigo}"
            }
            h.ok.setOnClickListener { _ ->
                it.pendente = false; salvar(); atualizar(); msg.text = "Mantido: ${it.codigo}"
            }
            h.linha.setOnLongClickListener { _ ->
                AlertDialog.Builder(this@MainActivity)
                    .setMessage("Apagar ${it.codigo}?")
                    .setPositiveButton("Apagar") { _, _ -> itens.remove(it); salvar(); atualizar() }
                    .setNegativeButton("Cancelar", null).show()
                true
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        tom?.release()
    }
}
