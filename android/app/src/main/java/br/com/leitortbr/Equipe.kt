package br.com.leitortbr

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Aviso de horário criado pelo Guilherme: em que dia, a que horas entrar e quando lembrar. */
data class Aviso(val dia: String, val entrada: String, val lembrete: String, val msg: String, val autor: String) {
    fun diaBonito(): String = try {
        SimpleDateFormat("dd/MM", Locale.US).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dia)!!)
    } catch (_: Exception) { dia }

    fun quandoLembrar(): Long? = try {
        val (h, m) = lembrete.split(":").map { it.toInt() }
        Calendar.getInstance().apply {
            time = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dia)!!
            set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    } catch (_: Exception) { null }

    fun textoAlarme() = "📢 Dia ${diaBonito()}: entrar no serviço às $entrada" + if (msg.isNotBlank()) "\n$msg" else ""
    fun req() = 500 + (dia.replace("-", "").toLongOrNull() ?: 0L).mod(400L).toInt()
}

/** Pontos da equipe e avisos de horário, pelo Firebase. */
object Equipe {
    private const val PONTOS = "pontos"
    private const val AVISOS = "avisos"
    private const val CANAL = "avisos"

    private fun db() = FirebaseFirestore.getInstance()

    // ---------- pontos ----------
    fun enviarPonto(ctx: Context, perfil: String, dia: String, m: LongArray) {
        if (!Nuvem.online(ctx)) return
        Nuvem.logar({
            db().collection(PONTOS).document("${dia}_$perfil".replace(Regex("[^A-Za-z0-9_\\-]"), "_")).set(mapOf(
                "perfil" to perfil, "dia" to dia, "e" to m[0], "sa" to m[1], "va" to m[2], "s" to m[3],
                "hora" to System.currentTimeMillis(),
            ))
        }, {})
    }

    /** Pontos de todos num dia: perfil -> [entrada, saída almoço, volta, saída]. */
    fun buscarPontos(ctx: Context, dia: String, fim: (Map<String, LongArray>?, String?) -> Unit) {
        if (!Nuvem.online(ctx)) { fim(null, "Internet não configurada"); return }
        Nuvem.logar({
            db().collection(PONTOS).whereEqualTo("dia", dia).get()
                .addOnSuccessListener { r ->
                    fim(r.documents.associate { d ->
                        (d.getString("perfil") ?: "?") to longArrayOf(
                            d.getLong("e") ?: 0, d.getLong("sa") ?: 0, d.getLong("va") ?: 0, d.getLong("s") ?: 0)
                    }, null)
                }
                .addOnFailureListener { fim(null, it.message) }
        }, { fim(null, it) })
    }

    // ---------- avisos ----------
    fun salvarAviso(ctx: Context, a: Aviso, fim: (Boolean, String?) -> Unit) {
        if (!Nuvem.online(ctx)) { fim(false, "Internet não configurada"); return }
        Nuvem.logar({
            db().collection(AVISOS).document(a.dia).set(mapOf(
                "dia" to a.dia, "entrada" to a.entrada, "lembrete" to a.lembrete, "msg" to a.msg, "autor" to a.autor,
                "hora" to System.currentTimeMillis(),
            )).addOnSuccessListener { agendarAvisos(ctx, listOf(a)); fim(true, null) }
                .addOnFailureListener { fim(false, it.message) }
        }, { fim(false, it) })
    }

    fun apagarAviso(ctx: Context, a: Aviso, fim: (Boolean, String?) -> Unit) {
        Nuvem.logar({
            db().collection(AVISOS).document(a.dia).delete()
                .addOnSuccessListener { Ponto.cancelar(ctx, Ponto.AVISO, a.req()); fim(true, null) }
                .addOnFailureListener { fim(false, it.message) }
        }, { fim(false, it) })
    }

    private fun ler(d: com.google.firebase.firestore.DocumentSnapshot) = Aviso(
        d.getString("dia") ?: d.id, d.getString("entrada") ?: "", d.getString("lembrete") ?: "",
        d.getString("msg") ?: "", d.getString("autor") ?: "",
    )

    /** Avisos de hoje em diante. */
    fun buscarAvisos(ctx: Context, fim: (List<Aviso>?, String?) -> Unit) {
        if (!Nuvem.online(ctx)) { fim(null, "Internet não configurada"); return }
        Nuvem.logar({
            db().collection(AVISOS).whereGreaterThanOrEqualTo("dia", Ponto.dia()).get()
                .addOnSuccessListener { r ->
                    val l = r.documents.map { ler(it) }.sortedBy { it.dia }
                    agendarAvisos(ctx, l); avisarNovos(ctx, l); fim(l, null)
                }
                .addOnFailureListener { fim(null, it.message) }
        }, { fim(null, it) })
    }

    /** Usado em segundo plano: busca e agenda sem precisar abrir o app. */
    fun sincronizarAgora(ctx: Context) {
        if (!Nuvem.online(ctx)) return
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser == null) Tasks.await(auth.signInAnonymously(), 30, TimeUnit.SECONDS)
        val r = Tasks.await(db().collection(AVISOS).whereGreaterThanOrEqualTo("dia", Ponto.dia()).get(), 30, TimeUnit.SECONDS)
        val l = r.documents.map { ler(it) }
        agendarAvisos(ctx, l); avisarNovos(ctx, l)
    }

    private fun agendarAvisos(ctx: Context, l: List<Aviso>) {
        val agora = System.currentTimeMillis()
        l.forEach { a ->
            val t = a.quandoLembrar() ?: return@forEach
            if (t > agora) Ponto.agendar(ctx, Ponto.AVISO, t, a.textoAlarme(), a.req())
        }
    }

    /** Notificação quando chega um aviso novo (ou alterado). */
    private fun avisarNovos(ctx: Context, l: List<Aviso>) {
        val p = ctx.getSharedPreferences("ponto", Context.MODE_PRIVATE)
        val vistos = p.getStringSet("avisosVistos", emptySet())!!.toMutableSet()
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CANAL, "Avisos de horário", NotificationManager.IMPORTANCE_HIGH))
        val pode = Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        l.forEach { a ->
            val chave = "${a.dia}|${a.entrada}|${a.lembrete}|${a.msg}"
            if (chave in vistos) return@forEach
            vistos.add(chave)
            if (!pode || a.autor == Perfis.atual(ctx)) return@forEach
            val abrir = PendingIntent.getActivity(ctx, a.req(), Intent(ctx, PontoActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(ctx, CANAL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("📢 Aviso de ${a.autor}: dia ${a.diaBonito()} entrar às ${a.entrada}")
                .setContentText(if (a.msg.isNotBlank()) a.msg else "O alarme vai lembrar às ${a.lembrete}.")
                .setContentIntent(abrir).setAutoCancel(true).build()
            try { NotificationManagerCompat.from(ctx).notify(a.req(), n) } catch (_: SecurityException) {}
        }
        p.edit().putStringSet("avisosVistos", vistos.toList().takeLast(60).toSet()).apply()
    }

    /** Liga a busca automática de avisos a cada hora (mesmo com o app fechado). */
    fun ligarSincronizacao(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            "avisos", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<AvisosWorker>(1, TimeUnit.HOURS).build()
        )
    }
}

class AvisosWorker(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    override fun doWork(): Result = try {
        Equipe.sincronizarAgora(applicationContext); Result.success()
    } catch (_: Exception) { Result.retry() }
}
