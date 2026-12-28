package br.com.leitortbr

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Tela cheia do alarme, aparece até com o celular bloqueado. */
class AlarmeActivity : AppCompatActivity() {

    private var tipo = Ponto.SAIDA
    private var texto: String? = null
    private val fechar = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { finish() }
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true); setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        tipo = intent.getIntExtra("tipo", Ponto.SAIDA)
        texto = intent.getStringExtra("texto")

        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#232F3E")); setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        raiz.addView(TextView(this).apply { text = "⏰"; textSize = 72f; gravity = Gravity.CENTER })
        raiz.addView(TextView(this).apply {
            text = SimpleDateFormat("HH:mm", Locale.US).format(Date()); textSize = 56f
            setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
        })
        raiz.addView(TextView(this).apply {
            text = texto ?: Ponto.titulo(tipo); textSize = 24f; setTextColor(Color.parseColor("#FF9900"))
            gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(32))
        })
        fun botao(t: String, cor: String, txt: String, acao: String) = MaterialButton(this).apply {
            text = t; textSize = 20f; setTextColor(Color.parseColor(txt))
            backgroundTintList = ColorStateList.valueOf(Color.parseColor(cor)); cornerRadius = dp(16)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(72)).apply { topMargin = dp(12) }
            setOnClickListener {
                startService(Intent(this@AlarmeActivity, AlarmeService::class.java).setAction(acao).putExtra("tipo", tipo).putExtra("texto", texto))
                finish()
            }
        }
        if (tipo in 0..3) raiz.addView(botao("✅ Bater o ponto", "#FF9900", "#232F3E", AlarmeService.ACAO_BATI))
        raiz.addView(botao("Adiar 5 minutos", "#37475A", "#FFFFFF", AlarmeService.ACAO_ADIAR))
        raiz.addView(botao("Parar", "#555555", "#FFFFFF", AlarmeService.ACAO_PARAR))
        setContentView(raiz)
        ContextCompat.registerReceiver(this, fechar, IntentFilter(AlarmeService.FECHAR), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onDestroy() { super.onDestroy(); try { unregisterReceiver(fechar) } catch (_: Exception) {} }
}
