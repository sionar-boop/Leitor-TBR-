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
    data class Item(val codigo: String, val distrito: String, val cidadeLida: String?, var pendente: Boolean)

    private val itens = mutableListOf<Item>()
    private var distrito = Distritos.lista.first().nome

    private lateinit var msg: TextView
    private lateinit var titulo: TextView
    private lateinit var contador: TextView
    private lateinit var totalTopo: TextView
    private lateinit var chips: ChipGroup
    private lateinit var adaptador: Adaptador
    private var tom: ToneGenerator? = null
    private val prefs by lazy { getSharedPreferences("leitor", Context.MODE_PRIVATE) }

    private val ler = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val codigo = r.data?.getStringExtra("tbr")
        if (r.resultCode == RESULT_OK && codigo != null) receber(codigo, r.data?.getStringExtra("cidade"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        msg = findViewById(R.id.msg)
        titulo = findViewById(R.id.titulo)
        contador = findViewById(R.id.contador)
        totalTopo = findViewById(R.id.totalTopo)
        chips = findViewById(R.id.distritos)

        carregar()
        try { tom = ToneGenerator(AudioManager.STREAM_MUSIC, 100) } catch (_: Exception) {}

        // botões de distrito
        Distritos.lista.forEach { d ->
            val c = Chip(this).apply {
                id = View.generateViewId()
                tag = d.nome
                isCheckable = true
                textSize = 15f
                isChecked = d.nome == distrito
                val st = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
                chipBackgroundColor = ColorStateList(st, intArrayOf(getColor(R.color.lima), getColor(R.color.cartao)))
                setTextColor(ColorStateList(st, intArrayOf(getColor(R.color.verde), getColor(R.color.texto))))
                checkedIconTint = ColorStateList.valueOf(getColor(R.color.verde))
                isCheckedIconVisible = true
                setOnCheckedChangeListener { _, marcado ->
                    if (marcado) { distrito = d.nome; prefs.edit().putString("distrito", distrito).apply(); atualizar() }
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
    private fun abrirLeitor() {
        if (abrindo) return
        abrindo = true
        ler.launch(Intent(this, ScanActivity::class.java).putExtra("total", doDistrito().size).putExtra("distrito", distrito))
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

    private fun receber(codigo: String, cidadeLida: String?) {
        itens.firstOrNull { it.codigo == codigo }?.let {
            som(Som.REPETIDO)
            msg.text = "⚠️ $codigo já foi bipado (${it.distrito})."
            return
        }
        val errado = cidadeLida != null && cidadeLida != distrito
        itens.add(Item(codigo, distrito, cidadeLida, errado))
        salvar(); atualizar()
        if (errado) {
            som(Som.ERRADO)
            msg.text = "❗ $codigo é de $cidadeLida, não de $distrito. Confira: ✕ apaga, ✓ mantém."
        } else {
            som(Som.OK)
            msg.text = if (cidadeLida == null) "✅ $codigo adicionado (cidade não lida)." else "✅ $codigo adicionado."
        }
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
            c.text = if (n > 0) "$nome ($n)" else nome
        }
        if (::adaptador.isInitialized) adaptador.notifyDataSetChanged()
    }

    // ---- sons ----
    enum class Som { OK, ERRADO, REPETIDO }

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
            }
            v.vibrate(efeito)
        } catch (_: Exception) {}
    }

    // ---- guardar no celular ----
    private fun salvar() {
        val a = JSONArray()
        itens.forEach {
            a.put(JSONObject().put("c", it.codigo).put("d", it.distrito).put("l", it.cidadeLida ?: JSONObject.NULL).put("p", it.pendente))
        }
        prefs.edit().putString("itens", a.toString()).apply()
    }

    private fun carregar() {
        distrito = prefs.getString("distrito", null)?.takeIf { n -> Distritos.lista.any { it.nome == n } } ?: distrito
        val txt = prefs.getString("itens", null)
        if (txt != null) {
            val a = JSONArray(txt)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                itens.add(Item(o.getString("c"), o.getString("d"), if (o.isNull("l")) null else o.getString("l"), o.optBoolean("p")))
            }
        } else {
            // lista da versão anterior (sem distritos) vai para o distrito atual
            prefs.getString("lista", "")!!.lines().map { it.trim() }.filter { it.isNotEmpty() }
                .forEach { itens.add(Item(it, distrito, null, false)) }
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
            h.codigo.setTextColor(if (it.pendente) Color.parseColor("#FF5252") else getColor(R.color.texto))
            h.linha.setBackgroundColor(if (it.pendente) Color.parseColor("#3A1414") else Color.TRANSPARENT)
            val info = when {
                it.pendente -> "Etiqueta: ${it.cidadeLida} — confira"
                it.cidadeLida != null && it.cidadeLida != it.distrito -> "Etiqueta: ${it.cidadeLida} — mantido"
                it.cidadeLida == null -> "cidade não lida"
                else -> null
            }
            h.info.visibility = if (info == null) View.GONE else View.VISIBLE
            h.info.text = info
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
