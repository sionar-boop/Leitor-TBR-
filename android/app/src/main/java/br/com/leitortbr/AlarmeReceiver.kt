package br.com.leitortbr

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/** Recebe a hora do alarme (ou o celular ligando) e dispara o toque. */
class AlarmeReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == "android.intent.action.MY_PACKAGE_REPLACED") {
            Ponto.replanejar(ctx); return
        }
        val tipo = intent.getIntExtra("tipo", Ponto.SAIDA)
        ContextCompat.startForegroundService(ctx, Intent(ctx, AlarmeService::class.java).putExtra("tipo", tipo).putExtra("texto", intent.getStringExtra("texto")))
    }
}
