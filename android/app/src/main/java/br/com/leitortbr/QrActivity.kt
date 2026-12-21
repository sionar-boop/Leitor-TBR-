package br.com.leitortbr

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/** QR Codes um por tela, numerados. Puxe para cima para o próximo. */
class QrActivity : AppCompatActivity() {

    private lateinit var tbrs: Array<String>
    private lateinit var hojes: BooleanArray
    private lateinit var quem: Array<String>
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tbrs = intent.getStringArrayExtra("tbrs") ?: emptyArray()
        hojes = intent.getBooleanArrayExtra("hojes") ?: BooleanArray(tbrs.size)
        quem = intent.getStringArrayExtra("quem") ?: Array(tbrs.size) { "" }
        title = intent.getStringExtra("titulo") ?: "QR Codes"

        val pager = ViewPager2(this).apply {
            orientation = ViewPager2.ORIENTATION_VERTICAL
            adapter = Paginas()
            setBackgroundColor(Color.WHITE)
        }
        setContentView(pager)
    }

    private fun gerarQr(texto: String, lado: Int): Bitmap {
        val m = QRCodeWriter().encode(texto, BarcodeFormat.QR_CODE, lado, lado, mapOf(EncodeHintType.MARGIN to 1))
        val px = IntArray(lado * lado) { i -> if (m[i % lado, i / lado]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(px, lado, lado, Bitmap.Config.ARGB_8888)
    }

    inner class Paginas : RecyclerView.Adapter<Paginas.VH>() {
        inner class VH(val raiz: LinearLayout, val num: TextView, val de: TextView, val img: ImageView, val cod: TextView, val info: TextView) :
            RecyclerView.ViewHolder(raiz)

        override fun getItemCount() = tbrs.size

        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
            val raiz = LinearLayout(p.context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setPadding(dp(16), dp(28), dp(16), dp(16))
            }
            val num = TextView(p.context).apply { textSize = 64f; setTextColor(Color.parseColor("#232F3E")); setTypeface(typeface, android.graphics.Typeface.BOLD) }
            val de = TextView(p.context).apply { textSize = 16f; setTextColor(Color.GRAY) }
            val lado = (resources.displayMetrics.widthPixels * 0.82).toInt()
            val img = ImageView(p.context).apply { layoutParams = LinearLayout.LayoutParams(lado, lado).apply { topMargin = dp(16) } }
            val cod = TextView(p.context).apply {
                textSize = 30f; setTextColor(Color.BLACK); typeface = android.graphics.Typeface.MONOSPACE
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) }
            }
            val info = TextView(p.context).apply { textSize = 15f; setTextColor(Color.DKGRAY); setPadding(0, dp(8), 0, 0); gravity = Gravity.CENTER }
            listOf(num, de, img, cod, info).forEach { raiz.addView(it) }
            return VH(raiz, num, de, img, cod, info)
        }

        override fun onBindViewHolder(h: VH, pos: Int) {
            h.num.text = "${pos + 1}"
            h.de.text = "de ${tbrs.size}" + if (pos < tbrs.size - 1) "   ·   puxe para cima ↑" else "   ·   último"
            h.img.setImageBitmap(gerarQr(tbrs[pos], 600))
            h.cod.text = tbrs[pos]
            h.cod.setBackgroundColor(if (hojes[pos]) Color.parseColor("#FFD54F") else Color.TRANSPARENT)
            h.info.text = listOfNotNull(
                quem.getOrNull(pos)?.takeIf { it.isNotEmpty() }?.let { "bipado por $it" },
                if (hojes[pos]) "📅 data de hoje ou já passou" else null,
            ).joinToString("\n")
        }
    }
}
