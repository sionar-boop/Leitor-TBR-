package br.com.leitortbr

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Size
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class ScanActivity : AppCompatActivity() {

    private lateinit var preview: PreviewView
    private lateinit var status: TextView
    private lateinit var executor: ExecutorService
    private var camera: Camera? = null
    private var luz = false

    @Volatile private var terminou = false
    private var ultimoTexto: String? = null
    private var vezes = 0

    private val leitorBarras get() = Leitores.barras
    private val leitorTexto get() = Leitores.texto

    private val pedirCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) abrirCamera() else {
            Toast.makeText(this, "Sem permissão da câmera não dá para ler.", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        setContentView(R.layout.activity_scan)
        preview = findViewById(R.id.preview)
        status = findViewById(R.id.status)
        executor = Executors.newSingleThreadExecutor()

        if (soTexto) findViewById<TextView>(R.id.dica).text = "🔤 Modo texto: aponte para o número TBR escrito"
        findViewById<TextView>(R.id.topo).text =
            "${intent.getStringExtra("distrito") ?: ""} · ${intent.getIntExtra("total", 0)} TBR"
        findViewById<MaterialButton>(R.id.btnCancelar).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.btnLuz).setOnClickListener {
            luz = !luz
            camera?.cameraControl?.enableTorch(luz)
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            abrirCamera()
        } else {
            pedirCamera.launch(Manifest.permission.CAMERA)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun abrirCamera() {
        val futuro = ProcessCameraProvider.getInstance(this)
        futuro.addListener({
            val provider = futuro.get()

            val prev = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }

            val resolucao = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                ).build()

            val analise = ImageAnalysis.Builder()
                .setResolutionSelector(resolucao)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analise.setAnalyzer(executor) { analisar(it) }

            try {
                provider.unbindAll()
                camera = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, prev, analise)
                // lanterna já ligada
                if (camera?.cameraInfo?.hasFlashUnit() == true) { luz = true; camera?.cameraControl?.enableTorch(true) }
            } catch (e: Exception) {
                Toast.makeText(this, "Não consegui abrir a câmera.", Toast.LENGTH_LONG).show()
                finish()
            }

            // Toque na tela para focar
            preview.setOnTouchListener { _, ev ->
                if (ev.action == MotionEvent.ACTION_UP) {
                    val p = preview.meteringPointFactory.createPoint(ev.x, ev.y)
                    camera?.cameraControl?.startFocusAndMetering(FocusMeteringAction.Builder(p).build())
                }
                true
            }
        }, ContextCompat.getMainExecutor(this))
    }

    // estado da leitura
    private var tbrFinal: String? = null
    private var cidade: String? = null
    private var dataLida: String? = null
    private var dataCand: String? = null
    private var dataVezes = 0
    private var horaTbr = 0L

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    private fun analisar(proxy: ImageProxy) {
        val media = proxy.image
        if (media == null || terminou) { proxy.close(); return }
        val img = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)

        // 1º: código de barras (rápido e certeiro)
        leitorBarras.process(img).addOnCompleteListener { tb ->
            if (terminou) { proxy.close(); return@addOnCompleteListener }
            // prioridade: quadrado (DataMatrix) > código de barras > texto escrito
            if (tb.isSuccessful) {
                val dm = tb.result.filter { it.format == Barcode.FORMAT_DATA_MATRIX }.firstNotNullOfOrNull { Tbr.parse(it.rawValue) }
                val barras = tb.result.filter { it.format != Barcode.FORMAT_DATA_MATRIX }.firstNotNullOfOrNull { Tbr.parse(it.rawValue) }
                if (!soTexto) { if (dm != null) definir(dm, 3) else if (barras != null) definir(barras, 2) }
            }

            // 2º: texto da etiqueta -> TBR escrito (etiqueta amassada) e a cidade/CEP
            leitorTexto.process(img).addOnCompleteListener { tt ->
                if (tt.isSuccessful && !terminou) {
                    val linhas = tt.result.textBlocks.flatMap { it.lines }.map { it.text }
                    if (soTexto && tbrFinal == null) { // número escrito só no botão "Ler texto"
                        val lido = linhas.firstNotNullOfOrNull { Tbr.parse(it) }
                        if (lido != null) {
                            if (lido == ultimoTexto) vezes++ else { ultimoTexto = lido; vezes = 1 }
                            if (vezes >= 2) definir(lido, 1)
                        }
                    }
                    val c = Distritos.identificar(linhas)
                    if (c != null && (cidade == null || cidade == Distritos.OUTRA)) cidade = c
                    // data: só vale quando a mesma data é lida 2 vezes seguidas
                    if (dataLida == null) DataEtiqueta.ler(linhas)?.let { d ->
                        if (d == dataCand) dataVezes++ else { dataCand = d; dataVezes = 1 }
                        if (dataVezes >= 2) dataLida = d
                    }
                }
                val t = tbrFinal
                when {
                    t == null -> status.text = ultimoTexto?.let { "Lendo: $it" } ?: "Procurando…"
                    // sem o quadrado ainda: dá 250 ms de chance para ele aparecer (corre junto com a leitura da cidade/data)
                    fonte < 3 && System.currentTimeMillis() - horaTbr < 250 -> status.text = "$t\nconferindo…"
                    cidade != null && cidade != Distritos.OUTRA && dataLida != null -> achou(t, cidade)
                    cidade != null && cidade != Distritos.OUTRA && System.currentTimeMillis() - horaTbr > 550 -> achou(t, cidade)
                    System.currentTimeMillis() - horaTbr > 800 -> achou(t, cidade) // não achou tudo a tempo
                    else -> status.text = "$t\nlendo cidade e data…"
                }
                proxy.close()
            }
        }
    }

    /** true = botão "Ler texto": lê só o número escrito. false = normal: só quadrado/código de barras. */
    private val soTexto by lazy { intent.getBooleanExtra("soTexto", false) }

    private var fonte = 0 // 3 = quadrado, 2 = código de barras, 1 = texto

    /** Guarda o TBR; uma fonte mais confiável substitui a anterior sem reiniciar a contagem. */
    private fun definir(codigo: String, prioridade: Int) {
        if (prioridade <= fonte) return
        if (tbrFinal == null) horaTbr = System.currentTimeMillis()
        tbrFinal = codigo; fonte = prioridade
    }

    private fun achou(codigo: String, cidadeLida: String?) {
        if (terminou) return
        terminou = true
        runOnUiThread {
            setResult(RESULT_OK, Intent().putExtra("tbr", codigo).putExtra("cidade", cidadeLida).putExtra("data", dataLida).putExtra("fonte", fonte))
            finish()
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        }
    }

    // volume aberto na câmera: não muda o som
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }
}
