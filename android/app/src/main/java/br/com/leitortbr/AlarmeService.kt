package br.com.leitortbr

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat

/** Toca o alarme alto e vibra até a pessoa responder (ou 3 minutos). */
class AlarmeService : Service() {

    private var player: MediaPlayer? = null
    private var vibrador: Vibrator? = null
    private var volumeAntigo = -1
    private var tipo = Ponto.SAIDA
    private var texto: String? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val t = intent?.getIntExtra("tipo", tipo) ?: tipo
        when (intent?.action) {
            ACAO_PARAR -> parar()
            ACAO_BATI -> {
                val p = Ponto.perfilDoPonto(this)
                if (p != null && t in 0..3) {
                    val agora = System.currentTimeMillis()
                    Ponto.marcar(this, p, t, agora)
                    parar()
                    confirmar(t, agora)
                } else parar()
            }
            ACAO_ADIAR -> { Ponto.adiar(this, t, 5, intent.getStringExtra("texto")); parar() }
            else -> { tipo = t; texto = intent?.getStringExtra("texto"); tocar() }
        }
        return START_NOT_STICKY
    }

    private fun pi(acao: String, req: Int) = PendingIntent.getService(
        this, req, Intent(this, AlarmeService::class.java).setAction(acao).putExtra("tipo", tipo).putExtra("texto", texto),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun tocar() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CANAL, "Alarme do ponto", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null); enableVibration(false); lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        val tela = PendingIntent.getActivity(
            this, 300, Intent(this, AlarmeActivity::class.java).putExtra("tipo", tipo).putExtra("texto", texto)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("⏰ " + (texto ?: Ponto.titulo(tipo)))
            .setContentText("Toque para abrir")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(tela, true)
            .setContentIntent(tela)
            .setOngoing(true)
            .apply { if (tipo in 0..3) addAction(0, "✅ Bater o ponto", pi(ACAO_BATI, 1)) }
            .addAction(0, "Adiar 5 min", pi(ACAO_ADIAR, 2))
            .addAction(0, "Parar", pi(ACAO_PARAR, 3))
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(1, n)

        // volume do alarme no máximo enquanto toca
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        try {
            volumeAntigo = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        } catch (_: Exception) {}

        try {
            player?.release()
            val som = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(this@AlarmeService, som)
                isLooping = true
                prepare(); start()
            }
        } catch (_: Exception) {}

        try {
            @Suppress("DEPRECATION")
            vibrador = if (Build.VERSION.SDK_INT >= 31)
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            else getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            @Suppress("DEPRECATION")
            vibrador?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 900, 400), 0),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        } catch (_: Exception) {}

        try { startActivity(Intent(this, AlarmeActivity::class.java).putExtra("tipo", tipo).putExtra("texto", texto).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}

        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ parar() }, 3 * 60_000L)
    }

    private fun parar() {
        handler.removeCallbacksAndMessages(null)
        try { player?.stop() } catch (_: Exception) {}
        player?.release(); player = null
        vibrador?.cancel()
        if (volumeAntigo >= 0) try {
            (getSystemService(Context.AUDIO_SERVICE) as AudioManager).setStreamVolume(AudioManager.STREAM_ALARM, volumeAntigo, 0)
        } catch (_: Exception) {}
        volumeAntigo = -1
        sendBroadcast(Intent(FECHAR).setPackage(packageName))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Aviso rápido de que o ponto foi marcado e qual é o próximo alarme. */
    private fun confirmar(t: Int, quando: Long) {
        try {
            val hh = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
            val p = Ponto.perfilDoPonto(this) ?: return
            val prox = Ponto.planejado(Ponto.marcas(this, p)).entries.firstOrNull { it.value > System.currentTimeMillis() }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel("ponto_ok", "Ponto marcado", NotificationManager.IMPORTANCE_DEFAULT))
            val abrir = PendingIntent.getActivity(this, 301, Intent(this, PontoActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            nm.notify(2, NotificationCompat.Builder(this, "ponto_ok")
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("✅ Ponto marcado: ${Ponto.nomes[t]} às ${hh.format(java.util.Date(quando))}")
                .setContentText(prox?.let { "Próximo alarme: ${hh.format(java.util.Date(it.value))} — ${Ponto.nomes[it.key]}" } ?: "Dia fechado. Bom descanso!")
                .setContentIntent(abrir).setAutoCancel(true).build())
        } catch (_: Exception) {}
    }

    override fun onDestroy() { super.onDestroy(); player?.release(); vibrador?.cancel() }

    companion object {
        const val CANAL = "ponto_alarme2"
        const val ACAO_PARAR = "parar"
        const val ACAO_BATI = "bati"
        const val ACAO_ADIAR = "adiar"
        const val FECHAR = "br.com.leitortbr.FECHAR_ALARME"
    }
}
