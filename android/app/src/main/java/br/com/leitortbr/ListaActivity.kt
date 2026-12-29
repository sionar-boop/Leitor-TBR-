package br.com.leitortbr

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.util.Size
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

/**
 * Lê vários TBR de uma vez apontando para uma tela (computador).
 * - QR Code com a lista dentro: lê todos, na ordem, sem erro, e já volta.
 * - Texto na tela: cada TBR só vale depois de lido igual 3 vezes; fica em ordem de cima para baixo.
 */
class ListaActivity : AppCompatActivity() {

    private lateinit var preview: PreviewView
    private lateinit var status: TextView
    private lateinit var lista: TextView
    private lateinit var btnAdd: MaterialButton
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var terminou = false
    private var ocupado = false

    private val vezes = mutableMapOf<String, Int>()   // TBR -> quantas leituras iguais
    private val posicao = mutableMapOf<String, Float>() // TBR -> altura na tela (para a ordem)
    private val CONFIRMA = 3

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private val pedirCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) abrirCamera() else { Toast.makeText(this, "Sem permissão da câmera.", Toast.LENGTH_LONG).show(); finish() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raiz = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        preview = PreviewView(this)
        raiz.addView(preview, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val topo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(10))
            setBackgroundColor(Color.parseColor("#CC000000"))
        }
        topo.addView(TextView(this).apply {
            text = "🖥 Ler lista da tela"; textSize = 20f; setTextColor(Color.WHITE); setTypeface(typeface, Typeface.BOLD)
        })
        topo.addView(TextView(this).apply {
            text = "Aponte para a lista de TBR no computador. Se tiver um QR com a lista, aponte para ele (lê tudo sem erro). Aumente o zoom da tela para ler melhor."
            textSize = 13f; setTextColor(getColor(R.color.lima))
        })
        status = TextView(this).apply { textSize = 16f; setTextColor(Color.WHITE); setPadding(0, dp(8), 0, 0); text = "Procurando…" }
        topo.addView(status)
        raiz.addView(topo, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        val baixo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(16))
            setBackgroundColor(Color.parseColor("#CC000000"))
        }
        lista = TextView(this).apply { textSize = 15f; setTextColor(getColor(R.color.lima)); typeface = Typeface.MONOSPACE }
        baixo.addView(ScrollView(this).apply { addView(lista) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)))
        val botoes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        botoes.addView(MaterialButton(this).apply {
            text = "Cancelar"; setTextColor(Color.WHITE); backgroundTintList = ColorStateList.valueOf(Color.parseColor("#333333"))
            layoutParams = LinearLayout.LayoutParams(0, dp(60), 1f).apply { marginEnd = dp(6) }
            setOnClickListener { finish() }
        })
        btnAdd = MaterialButton(this).apply {
            text = "Adicionar 0"; isEnabled = false
            setTextColor(Color.parseColor("#232F3E")); backgroundTintList = ColorStateList.valueOf(Color.parseColor("#FF9900"))
            layoutParams = LinearLayout.LayoutParams(0, dp(60), 1.4f).apply { marginStart = dp(6) }
            setOnClickListener { devolver(confirmados(), 1) }
        }
        botoes.addView(btnAdd)
        baixo.addView(botoes)
        raiz.addView(baixo, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        setContentView(raiz)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) abrirCamera()
        else pedirCamera.launch(Manifest.permission.CAMERA)
    }

    private fun abrirCamera() {
        val f = ProcessCameraProvider.getInstance(this)
        f.addListener({
            val provider = f.get()
            val prev = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
            val analise = ImageAnalysis.Builder()
                .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(
                    ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            analise.setAnalyzer(executor) { analisar(it) }
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, prev, analise) // sem lanterna: reflete na tela
            } catch (_: Exception) { finish() }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun confirmados(): List<String> =
        vezes.filter { it.value >= CONFIRMA }.keys.sortedBy { posicao[it] ?: 0f }

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    private fun analisar(proxy: ImageProxy) {
        val media = proxy.image
        if (media == null || terminou || ocupado) { proxy.close(); return }
        ocupado = true
        val img = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
        // 1º QR Code / quadrado com a lista: exato
        Leitores.lista.process(img).addOnCompleteListener { tq ->
            val doQr = if (tq.isSuccessful) tq.result.flatMap { Tbr.todos(it.rawValue) }.distinct() else emptyList()
            if (doQr.isNotEmpty() && !terminou) { proxy.close(); ocupado = false; devolver(doQr, 5); return@addOnCompleteListener }
            // 2º texto da tela, conferido 3 vezes
            Leitores.texto.process(img).addOnCompleteListener { tt ->
                if (tt.isSuccessful && !terminou) {
                    val vistos = mutableSetOf<String>()
                    tt.result.textBlocks.flatMap { it.lines }.forEach { linha ->
                        Tbr.todos(linha.text.replace(Regex("T\\s?8\\s?R", RegexOption.IGNORE_CASE), "TBR")).forEach { t ->
                            if (vistos.add(t)) {
                                vezes[t] = (vezes[t] ?: 0) + 1
                                posicao[t] = (linha.boundingBox?.top ?: 0).toFloat()
                            }
                        }
                    }
                    val ok = confirmados()
                    val lendo = vezes.count { it.value < CONFIRMA }
                    status.text = "✅ ${ok.size} confirmados" + if (lendo > 0) "  ·  conferindo $lendo…" else ""
                    lista.text = ok.mapIndexed { i, t -> "${i + 1}. $t" }.joinToString("\n")
                    btnAdd.text = "Adicionar ${ok.size}"
                    btnAdd.isEnabled = ok.isNotEmpty()
                }
                proxy.close(); ocupado = false
            }
        }
    }

    /** fonte 5 = QR da lista (exato), 1 = texto (vai em vermelho para conferir). */
    private fun devolver(l: List<String>, fonte: Int) {
        if (terminou || l.isEmpty()) return
        terminou = true
        runOnUiThread {
            setResult(RESULT_OK, Intent().putExtra("lista", l.toTypedArray()).putExtra("fonte", fonte))
            finish()
        }
    }

    override fun onDestroy() { super.onDestroy(); executor.shutdown() }
}
