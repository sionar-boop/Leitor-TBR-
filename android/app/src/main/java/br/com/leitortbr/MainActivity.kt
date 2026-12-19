package br.com.leitortbr

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    private lateinit var notas: EditText
    private lateinit var msg: TextView
    private lateinit var contador: TextView
    private var bip: ToneGenerator? = null
    private val prefs by lazy { getSharedPreferences("leitor", Context.MODE_PRIVATE) }

    private val ler = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val codigo = r.data?.getStringExtra("tbr")
        if (r.resultCode == RESULT_OK && codigo != null) {
            tocarBip()
            adicionar(codigo)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        notas = findViewById(R.id.notas)
        msg = findViewById(R.id.msg)
        contador = findViewById(R.id.contador)

        notas.setText(prefs.getString("lista", ""))
        atualizarContador()
        notas.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { salvar() }
        })

        try { bip = ToneGenerator(AudioManager.STREAM_MUSIC, 100) } catch (_: Exception) {}

        findViewById<MaterialButton>(R.id.btnLer).setOnClickListener {
            ler.launch(Intent(this, ScanActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnCopiar).setOnClickListener { copiarTudo() }
        findViewById<MaterialButton>(R.id.btnDesfazer).setOnClickListener {
            val l = linhas().toMutableList()
            if (l.isEmpty()) return@setOnClickListener
            val tirado = l.removeAt(l.lastIndex)
            notas.setText(if (l.isEmpty()) "" else l.joinToString("\n") + "\n")
            msg.text = "Apagado: $tirado"
        }
        findViewById<MaterialButton>(R.id.btnLimpar).setOnClickListener {
            if (linhas().isEmpty()) return@setOnClickListener
            AlertDialog.Builder(this)
                .setMessage("Apagar todos os códigos da lista?")
                .setPositiveButton("Sim, apagar") { _, _ -> notas.setText(""); msg.text = "Lista limpa." }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    private fun linhas(): List<String> =
        notas.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }

    private fun adicionar(codigo: String) {
        if (linhas().contains(codigo)) {
            msg.text = "⚠️ $codigo já está na lista."
            return
        }
        val atual = notas.text.toString().trimEnd()
        notas.setText((if (atual.isEmpty()) "" else "$atual\n") + codigo + "\n")
        notas.setSelection(notas.text.length)
        msg.text = "✅ $codigo adicionado."
    }

    private fun copiarTudo() {
        val l = linhas()
        if (l.isEmpty()) { msg.text = "A lista está vazia."; return }
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("TBR", l.joinToString("\n")))
        msg.text = "📋 ${l.size} códigos copiados. É só colar no programa."
    }

    private fun salvar() {
        prefs.edit().putString("lista", notas.text.toString()).apply()
        atualizarContador()
    }

    private fun atualizarContador() {
        val n = linhas().size
        contador.text = if (n == 1) "1 código" else "$n códigos"
    }

    @Suppress("DEPRECATION")
    private fun tocarBip() {
        try { bip?.startTone(ToneGenerator.TONE_PROP_BEEP, 200) } catch (_: Exception) {}
        try {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31)
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            else getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(120, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        super.onDestroy()
        bip?.release()
    }
}
