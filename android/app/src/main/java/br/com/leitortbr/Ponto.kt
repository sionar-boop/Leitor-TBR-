package br.com.leitortbr

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import java.util.Calendar

/**
 * Pontos do dia (entrada, saída p/ almoço, volta, saída) e os alarmes que lembram de bater.
 * Saída prevista = entrada + 9 h de serviço + tempo de almoço (1 h até a volta ser batida).
 */
object Ponto {
    const val ENTRADA = 0
    const val SAIDA_ALMOCO = 1
    const val VOLTA_ALMOCO = 2
    const val SAIDA = 3
    const val TESTE = 9
    const val AVISO = 10
    val nomes = listOf("Entrada", "Saída para o almoço", "Volta do almoço", "Saída")

    private const val H = 3_600_000L
    const val HORAS_SERVICO = 9

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ponto", Context.MODE_PRIVATE)
    fun dia() = Nuvem.diaDe(System.currentTimeMillis())

    /** Perfil dono dos alarmes (quem bateu o ponto neste celular). */
    fun perfilDoPonto(ctx: Context): String? = prefs(ctx).getString("perfilPonto", null)

    fun marcas(ctx: Context, perfil: String, dia: String = dia()): LongArray {
        val txt = prefs(ctx).getString("p_${perfil}_$dia", null) ?: return LongArray(4)
        val a = JSONArray(txt)
        return LongArray(4) { a.optLong(it, 0L) }
    }

    fun marcar(ctx: Context, perfil: String, indice: Int, ms: Long) {
        val m = marcas(ctx, perfil)
        m[indice] = ms
        val a = JSONArray(); m.forEach { a.put(it) }
        prefs(ctx).edit().putString("p_${perfil}_${dia()}", a.toString()).putString("perfilPonto", perfil).apply()
        replanejar(ctx)
        Equipe.enviarPonto(ctx, perfil, dia(), m)
    }

    fun zerar(ctx: Context, perfil: String) {
        prefs(ctx).edit().remove("p_${perfil}_${dia()}").apply()
        replanejar(ctx)
    }

    private fun meioDia(ref: Long): Long = Calendar.getInstance().apply {
        timeInMillis = ref; set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Horários dos próximos alarmes, a partir dos pontos já batidos. */
    fun planejado(m: LongArray): Map<Int, Long> {
        val r = linkedMapOf<Int, Long>()
        val e = m[ENTRADA]
        if (e == 0L || m[SAIDA] != 0L) return r
        if (m[SAIDA_ALMOCO] == 0L) {
            val almoco = meioDia(e)
            r[SAIDA_ALMOCO] = if (e < almoco - 30 * 60_000L) almoco else e + 4 * H
        } else if (m[VOLTA_ALMOCO] == 0L) {
            r[VOLTA_ALMOCO] = m[SAIDA_ALMOCO] + H
        }
        val almocoDur = if (m[SAIDA_ALMOCO] != 0L && m[VOLTA_ALMOCO] != 0L) m[VOLTA_ALMOCO] - m[SAIDA_ALMOCO] else H
        r[SAIDA] = e + HORAS_SERVICO * H + almocoDur
        return r
    }

    fun replanejar(ctx: Context) {
        val p = perfilDoPonto(ctx)
        val plano = if (p == null) emptyMap() else planejado(marcas(ctx, p))
        val agora = System.currentTimeMillis()
        for (tipo in listOf(SAIDA_ALMOCO, VOLTA_ALMOCO, SAIDA)) {
            val t = plano[tipo]
            if (t != null && t > agora) agendar(ctx, tipo, t) else cancelar(ctx, tipo)
        }
    }

    private fun acao(ctx: Context, tipo: Int, texto: String? = null, req: Int = 100 + tipo) = PendingIntent.getBroadcast(
        ctx, req, Intent(ctx, AlarmeReceiver::class.java).putExtra("tipo", tipo).putExtra("texto", texto),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun agendar(ctx: Context, tipo: Int, quando: Long, texto: String? = null, req: Int = 100 + tipo) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val mostrar = PendingIntent.getActivity(
            ctx, 200, Intent(ctx, PontoActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(quando, mostrar), acao(ctx, tipo, texto, req))
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, acao(ctx, tipo, texto, req))
        }
    }

    fun cancelar(ctx: Context, tipo: Int, req: Int = 100 + tipo) {
        (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(acao(ctx, tipo, null, req))
    }

    fun adiar(ctx: Context, tipo: Int, minutos: Int, texto: String? = null) =
        agendar(ctx, tipo, System.currentTimeMillis() + minutos * 60_000L, texto, if (tipo == AVISO) 499 else 100 + tipo)

    fun titulo(tipo: Int) = when (tipo) {
        SAIDA_ALMOCO -> "Bater o ponto: saída para o almoço"
        VOLTA_ALMOCO -> "Bater o ponto: volta do almoço"
        SAIDA -> "Bater o ponto: SAÍDA"
        TESTE -> "Teste do alarme do ponto"
        AVISO -> "Aviso do horário de serviço"
        else -> "Bater o ponto"
    }
}
