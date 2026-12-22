package br.com.leitortbr

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.appcompat.app.AlertDialog
import androidx.core.content.pm.PackageInfoCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Confere no GitHub se saiu versão nova e oferece baixar. */
object Atualizacao {
    private const val API = "https://api.github.com/repos/sionar-boop/Leitor-TBR-/releases/latest"
    const val APK = "https://github.com/sionar-boop/Leitor-TBR-/releases/latest/download/LeitorTBR.apk"
    private var avisou = false

    fun versaoAtual(a: Activity): Long = try {
        PackageInfoCompat.getLongVersionCode(a.packageManager.getPackageInfo(a.packageName, 0))
    } catch (_: Exception) { 0L }

    fun verificar(a: Activity) {
        if (avisou) return
        Thread {
            try {
                val c = URL(API).openConnection() as HttpURLConnection
                c.connectTimeout = 6000; c.readTimeout = 6000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                val nova = JSONObject(c.inputStream.bufferedReader().readText())
                    .getString("tag_name").removePrefix("v").toLongOrNull() ?: return@Thread
                if (nova > versaoAtual(a)) a.runOnUiThread {
                    if (a.isFinishing || avisou) return@runOnUiThread
                    avisou = true
                    AlertDialog.Builder(a)
                        .setTitle("🔄 Atualização disponível")
                        .setMessage("Saiu a versão $nova do Leitor TBR (você está na ${versaoAtual(a)}).\n\nBaixe e instale por cima. Suas listas continuam salvas.")
                        .setPositiveButton("Baixar agora") { _, _ -> a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(APK))) }
                        .setNegativeButton("Depois", null)
                        .show()
                }
            } catch (_: Exception) {}
        }.start()
    }
}
