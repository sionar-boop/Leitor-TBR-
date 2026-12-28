package br.com.leitortbr

import android.Manifest
import android.app.DatePickerDialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.google.android.material.button.MaterialButton
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Bater o ponto e ver os próximos alarmes. */
class PontoActivity : AppCompatActivity() {

    private lateinit var perfil: String
    private lateinit var caixa: LinearLayout
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun hhmm(ms: Long) = SimpleDateFormat("HH:mm", Locale.US).format(Date(ms))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        perfil = Perfis.atual(this)
        caixa = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(20), dp(16), dp(24)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(getColor(R.color.fundo)); addView(caixa) })
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onResume() { super.onResume(); montar() }

    private fun texto(t: String, tam: Float, cor: Int, negrito: Boolean = false, topo: Int = 0) = TextView(this).apply {
        text = t; textSize = tam; setTextColor(cor); if (negrito) setTypeface(typeface, Typeface.BOLD); setPadding(0, dp(topo), 0, 0)
    }

    private fun botao(t: String, cor: Int, corTexto: Int, alto: Int = 56, acao: () -> Unit) = MaterialButton(this).apply {
        text = t; setTextColor(corTexto); backgroundTintList = ColorStateList.valueOf(cor); cornerRadius = dp(14)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(alto)).apply { topMargin = dp(8) }
        setOnClickListener { acao() }
    }

    private fun montar() {
        caixa.removeAllViews()
        val m = Ponto.marcas(this, perfil)
        caixa.addView(texto("⏰ Ponto", 28f, Color.WHITE, true))
        caixa.addView(texto("👤 $perfil · hoje, " + SimpleDateFormat("dd/MM", Locale.US).format(Date()), 15f, getColor(R.color.apagado)))

        val proximo = (0..3).firstOrNull { m[it] == 0L }
        for (i in 0..3) {
            val linha = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.notas_fundo); setPadding(dp(14), dp(10), dp(10), dp(10))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) }
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
            col.addView(texto(Ponto.nomes[i], 15f, getColor(R.color.apagado)))
            col.addView(texto(if (m[i] != 0L) hhmm(m[i]) else "—", 26f, if (m[i] != 0L) getColor(R.color.lima) else getColor(R.color.texto), true))
            linha.addView(col)
            linha.setOnLongClickListener { editar(i); true }
            if (i == proximo) linha.addView(MaterialButton(this).apply {
                text = "Bater agora"; setTextColor(Color.parseColor("#232F3E"))
                backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FF9900")); cornerRadius = dp(12)
                setOnClickListener { Ponto.marcar(this@PontoActivity, perfil, i, System.currentTimeMillis()); montar() }
            })
            caixa.addView(linha)
        }
        caixa.addView(texto("Segure um horário para corrigir.", 12f, getColor(R.color.apagado), topo = 6))

        // resumo e próximos alarmes
        val plano = Ponto.planejado(m)
        if (m[Ponto.SAIDA] != 0L && m[Ponto.ENTRADA] != 0L) {
            val almoco = if (m[1] != 0L && m[2] != 0L) m[2] - m[1] else 0L
            val min = ((m[Ponto.SAIDA] - m[Ponto.ENTRADA] - almoco) / 60_000L).toInt()
            caixa.addView(texto("✅ Dia fechado: ${min / 60}h${"%02d".format(min % 60)} de serviço", 18f, getColor(R.color.lima), true, 18))
        } else if (plano.isNotEmpty()) {
            caixa.addView(texto("Próximos alarmes", 16f, Color.WHITE, true, 18))
            plano.forEach { (tipo, t) ->
                val passou = t <= System.currentTimeMillis()
                caixa.addView(texto((if (passou) "⌛ " else "🔔 ") + hhmm(t) + " — " + Ponto.nomes[tipo] + if (passou) " (já passou)" else "",
                    17f, if (tipo == Ponto.SAIDA) Color.parseColor("#FF9900") else getColor(R.color.texto), tipo == Ponto.SAIDA, 4))
            }
            caixa.addView(texto("Saída = entrada + ${Ponto.HORAS_SERVICO}h de serviço + almoço (1h até bater a volta).", 12f, getColor(R.color.apagado), topo = 4))
        } else {
            caixa.addView(texto("Toque em \"Bater agora\" na Entrada para ligar os alarmes do dia.", 15f, getColor(R.color.texto), topo = 18))
        }

        // avisos de horário (todos veem; o Guilherme cria)
        caixa.addView(texto("📢 Avisos de horário", 16f, Color.WHITE, true, 24))
        val boxAvisos = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        caixa.addView(boxAvisos)
        boxAvisos.addView(texto("Carregando…", 14f, getColor(R.color.apagado), topo = 4))
        Equipe.buscarAvisos(this) { l, erro ->
            if (isFinishing) return@buscarAvisos
            boxAvisos.removeAllViews()
            when {
                l == null -> boxAvisos.addView(texto("Não consegui buscar: ${erro ?: "erro"}", 14f, getColor(R.color.apagado), topo = 4))
                l.isEmpty() -> boxAvisos.addView(texto("Nenhum aviso para os próximos dias.", 14f, getColor(R.color.apagado), topo = 4))
                else -> l.forEach { a ->
                    val t = texto("🗓 ${a.diaBonito()} — entrar às ${a.entrada}  ·  🔔 ${a.lembrete}" +
                        (if (a.msg.isNotBlank()) "\n${a.msg}" else "") + "\npor ${a.autor}", 16f, getColor(R.color.texto), topo = 8)
                    if (Perfis.ehAdmin(this)) t.setOnLongClickListener {
                        AlertDialog.Builder(this).setMessage("Apagar o aviso do dia ${a.diaBonito()}?")
                            .setPositiveButton("Apagar") { _, _ -> Equipe.apagarAviso(this, a) { _, _ -> montar() } }
                            .setNegativeButton("Cancelar", null).show(); true
                    }
                    boxAvisos.addView(t)
                }
            }
        }
        if (Perfis.ehAdmin(this)) {
            caixa.addView(botao("➕ Criar aviso de horário", Color.parseColor("#FF9900"), Color.parseColor("#232F3E")) { criarAviso() })
            caixa.addView(texto("Segure um aviso para apagar.", 12f, getColor(R.color.apagado), topo = 4))

            // painel da equipe: quem já bateu o ponto hoje
            caixa.addView(texto("👥 Equipe hoje", 16f, Color.WHITE, true, 24))
            val boxEquipe = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            caixa.addView(boxEquipe)
            boxEquipe.addView(texto("Carregando…", 14f, getColor(R.color.apagado), topo = 4))
            Equipe.buscarPontos(this, Ponto.dia()) { mapa, erro ->
                if (isFinishing) return@buscarPontos
                boxEquipe.removeAllViews()
                if (mapa == null) { boxEquipe.addView(texto("Não consegui buscar: ${erro ?: "erro"}", 14f, getColor(R.color.apagado), topo = 4)); return@buscarPontos }
                val nomes = (Perfis.nomes(this) + mapa.keys).distinct()
                nomes.forEach { n ->
                    val p = mapa[n]
                    if (p == null || p[0] == 0L) {
                        if (n != "Outro" || p != null) boxEquipe.addView(texto("⏳ $n — ainda não bateu a entrada", 16f, Color.parseColor("#FF8A80"), topo = 8))
                    } else {
                        val partes = listOfNotNull("entrada ${hhmm(p[0])}",
                            p[1].takeIf { it != 0L }?.let { "almoço ${hhmm(it)}" },
                            p[2].takeIf { it != 0L }?.let { "volta ${hhmm(it)}" },
                            p[3].takeIf { it != 0L }?.let { "saída ${hhmm(it)}" })
                        boxEquipe.addView(texto("✅ $n — " + partes.joinToString(" · "), 16f, getColor(R.color.lima), topo = 8))
                    }
                }
            }
        }

        // checagens que fazem o alarme tocar com o app fechado
        caixa.addView(texto("Para o alarme tocar com o app fechado", 16f, Color.WHITE, true, 24))
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifOk = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val telaOk = Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()
        val bateriaOk = (getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)
        fun item(ok: Boolean, nome: String, abrir: () -> Unit) {
            if (ok) caixa.addView(texto("✅ $nome", 15f, getColor(R.color.lima), topo = 4))
            else caixa.addView(botao("⚠️ Ativar: $nome", getColor(R.color.cartao), Color.WHITE) { abrir() })
        }
        item(notifOk, "notificações") {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
        item(telaOk, "alarme na tela bloqueada") {
            if (Build.VERSION.SDK_INT >= 34) startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
        }
        item(bateriaOk, "não economizar bateria neste app") {
            try {
                @Suppress("BatteryLife")
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
            } catch (_: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }

        caixa.addView(botao("🔔 Testar alarme (toca em 10 segundos)", getColor(R.color.lima), getColor(R.color.verde)) {
            Ponto.agendar(this, Ponto.TESTE, System.currentTimeMillis() + 10_000L)
            AlertDialog.Builder(this).setMessage("O alarme de teste vai tocar em 10 segundos. Pode bloquear o celular para ver se toca.")
                .setPositiveButton("OK", null).show()
        })
        if (m.any { it != 0L }) caixa.addView(botao("Zerar o ponto de hoje", getColor(R.color.cartao), Color.WHITE) {
            AlertDialog.Builder(this).setMessage("Apagar os pontos de hoje e cancelar os alarmes?")
                .setPositiveButton("Zerar") { _, _ -> Ponto.zerar(this, perfil); montar() }
                .setNegativeButton("Cancelar", null).show()
        })
    }

    /** Guilherme escolhe o dia, o horário de entrar, a hora do lembrete e uma mensagem. */
    private fun criarAviso() {
        val amanha = Calendar.getInstance().apply { add(Calendar.DAY_OF_MONTH, 1) }
        DatePickerDialog(this, { _, a, mes, d ->
            val dia = "%04d-%02d-%02d".format(a, mes + 1, d)
            TimePickerDialog(this, { _, h, min ->
                val entrada = "%02d:%02d".format(h, min)
                val lemb = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, min); add(Calendar.MINUTE, -60) }
                AlertDialog.Builder(this).setMessage("Entrada às $entrada.\nAgora escolha a hora em que o alarme vai lembrar todo mundo.")
                    .setPositiveButton("Escolher") { _, _ ->
                        TimePickerDialog(this, { _, h2, m2 ->
                            val lembrete = "%02d:%02d".format(h2, m2)
                            val campo = EditText(this).apply { hint = "Mensagem (opcional)" }
                            AlertDialog.Builder(this).setTitle("Mensagem do aviso").setView(campo)
                                .setPositiveButton("Salvar") { _, _ ->
                                    val av = Aviso(dia, entrada, lembrete, campo.text.toString().trim(), perfil)
                                    Equipe.salvarAviso(this, av) { ok, erro ->
                                        AlertDialog.Builder(this).setMessage(
                                            if (ok) "Aviso salvo! O alarme vai tocar às $lembrete do dia ${av.diaBonito()} no celular de todos (pode levar até 1 hora para chegar em quem está com o app fechado)."
                                            else "Não consegui salvar: ${erro ?: "erro"}"
                                        ).setPositiveButton("OK", null).show()
                                        montar()
                                    }
                                }.setNegativeButton("Cancelar", null).show()
                        }, lemb.get(Calendar.HOUR_OF_DAY), lemb.get(Calendar.MINUTE), true).show()
                    }.setNegativeButton("Cancelar", null).show()
            }, 7, 0, true).show()
        }, amanha.get(Calendar.YEAR), amanha.get(Calendar.MONTH), amanha.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun editar(i: Int) {
        val m = Ponto.marcas(this, perfil)
        val c = Calendar.getInstance().apply { if (m[i] != 0L) timeInMillis = m[i] }
        TimePickerDialog(this, { _, h, min ->
            val t = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, min); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
            Ponto.marcar(this, perfil, i, t.timeInMillis); montar()
        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
    }
}
