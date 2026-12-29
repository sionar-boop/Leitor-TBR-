package br.com.leitortbr

import android.content.Context
import androidx.camera.lifecycle.ProcessCameraProvider
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/** Leitores do Google criados uma vez e reaproveitados, para a câmera abrir e ler mais rápido. */
object Leitores {
    val barras by lazy {
        BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_CODE_128, Barcode.FORMAT_DATA_MATRIX).build())
    }
    /** Para a lista na tela: QR Code (com vários TBR dentro) e quadrado. */
    val lista by lazy {
        BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE, Barcode.FORMAT_DATA_MATRIX).build())
    }
    val texto by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /** Chamado quando o app abre: já deixa câmera e leitores prontos. */
    fun aquecer(ctx: Context) {
        Thread {
            try { barras; texto } catch (_: Exception) {}
        }.start()
        try { ProcessCameraProvider.getInstance(ctx.applicationContext) } catch (_: Exception) {}
    }
}
