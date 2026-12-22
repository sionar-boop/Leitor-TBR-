package br.com.leitortbr

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Um bipe enviado: fica guardado 30 dias (código, dia, hora e quem bipou). */
data class Bipe(
    val tbr: String,
    val distrito: String,
    val dia: String,      // aaaa-MM-dd
    val hora: Long,       // milissegundos
    val perfil: String,
    val hoje: Boolean,    // data da etiqueta = dia do bipe
)

/**
 * Guarda e busca os envios. Com o Firebase configurado, junta os celulares pela internet;
 * sem ele, guarda só neste celular.
 */
object Nuvem {
    private const val TRINTA_DIAS = 30L * 24 * 60 * 60 * 1000
    private const val COLECAO = "bipes"

    fun diaDe(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

    fun online(ctx: Context): Boolean = FirebaseApp.getApps(ctx).isNotEmpty() || try {
        FirebaseApp.initializeApp(ctx) != null
    } catch (_: Exception) { false }

    private fun logar(ok: () -> Unit, erro: (String) -> Unit) {
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser != null) { ok(); return }
        auth.signInAnonymously()
            .addOnSuccessListener { ok() }
            .addOnFailureListener { erro("Sem conexão com o servidor (${it.message})") }
    }

    private fun idDe(b: Bipe) = "${b.dia}_${b.distrito}_${b.tbr}_${b.perfil}".replace(Regex("[^A-Za-z0-9_\\-]"), "_")

    fun enviar(ctx: Context, lista: List<Bipe>, fim: (Boolean, String?) -> Unit) {
        if (!online(ctx)) {
            val todos = locais(ctx).associateBy { idDe(it) }.toMutableMap()
            lista.forEach { todos[idDe(it)] = it }
            salvarLocais(ctx, todos.values.toList())
            fim(true, null); return
        }
        logar({
            val db = FirebaseFirestore.getInstance()
            val partes = lista.chunked(400)
            if (partes.isEmpty()) { fim(true, null); return@logar }
            var faltam = partes.size
            var falhou = false
            partes.forEach { parte ->
                val lote = db.batch()
                parte.forEach { b ->
                    lote.set(db.collection(COLECAO).document(idDe(b)), mapOf(
                        "tbr" to b.tbr, "distrito" to b.distrito, "dia" to b.dia,
                        "hora" to b.hora, "perfil" to b.perfil, "hoje" to b.hoje,
                    ))
                }
                lote.commit()
                    .addOnSuccessListener { faltam--; if (faltam == 0 && !falhou) fim(true, null) }
                    .addOnFailureListener { if (!falhou) { falhou = true; fim(false, it.message) } }
            }
        }, { fim(false, it) })
    }

    /** Busca os envios de um dia (todos os distritos e pessoas; o filtro é feito na tela). */
    fun buscar(ctx: Context, dia: String, fim: (List<Bipe>?, String?) -> Unit) {
        if (!online(ctx)) { fim(locais(ctx).filter { it.dia == dia }, null); return }
        logar({
            FirebaseFirestore.getInstance().collection(COLECAO).whereEqualTo("dia", dia).get()
                .addOnSuccessListener { r ->
                    fim(r.documents.mapNotNull { d ->
                        try {
                            Bipe(d.getString("tbr")!!, d.getString("distrito")!!, d.getString("dia")!!,
                                d.getLong("hora") ?: 0L, d.getString("perfil") ?: "?", d.getBoolean("hoje") ?: false)
                        } catch (_: Exception) { null }
                    }, null)
                }
                .addOnFailureListener { fim(null, it.message) }
        }, { fim(null, it) })
    }

    private fun ler(d: com.google.firebase.firestore.DocumentSnapshot): Bipe? = try {
        Bipe(d.getString("tbr")!!, d.getString("distrito")!!, d.getString("dia")!!,
            d.getLong("hora") ?: 0L, d.getString("perfil") ?: "?", d.getBoolean("hoje") ?: false)
    } catch (_: Exception) { null }

    /** Procura um TBR em todo o histórico (30 dias). */
    fun pesquisar(ctx: Context, tbr: String, fim: (List<Bipe>?, String?) -> Unit) {
        if (!online(ctx)) { fim(locais(ctx).filter { it.tbr == tbr }.sortedBy { it.hora }, null); return }
        logar({
            FirebaseFirestore.getInstance().collection(COLECAO).whereEqualTo("tbr", tbr).get()
                .addOnSuccessListener { r -> fim(r.documents.mapNotNull { ler(it) }.sortedBy { it.hora }, null) }
                .addOnFailureListener { fim(null, it.message) }
        }, { fim(null, it) })
    }

    /** Apaga um TBR enviado (de todos que biparam ele naquele dia e rota). */
    fun apagar(ctx: Context, b: Bipe, fim: (Boolean, String?) -> Unit) {
        if (!online(ctx)) {
            salvarLocais(ctx, locais(ctx).filterNot { it.tbr == b.tbr && it.dia == b.dia && it.distrito == b.distrito })
            fim(true, null); return
        }
        logar({
            val db = FirebaseFirestore.getInstance()
            db.collection(COLECAO).whereEqualTo("tbr", b.tbr).get()
                .addOnSuccessListener { r ->
                    val alvo = r.documents.filter { it.getString("dia") == b.dia && it.getString("distrito") == b.distrito }
                    if (alvo.isEmpty()) { fim(true, null); return@addOnSuccessListener }
                    val lote = db.batch(); alvo.forEach { lote.delete(it.reference) }
                    lote.commit().addOnSuccessListener { fim(true, null) }.addOnFailureListener { fim(false, it.message) }
                }
                .addOnFailureListener { fim(false, it.message) }
        }, { fim(false, it) })
    }

    /** Apaga o que tem mais de 30 dias. */
    fun limparAntigos(ctx: Context) {
        val limite = System.currentTimeMillis() - TRINTA_DIAS
        salvarLocais(ctx, locais(ctx).filter { it.hora >= limite })
        if (!online(ctx)) return
        logar({
            val db = FirebaseFirestore.getInstance()
            db.collection(COLECAO).whereLessThan("hora", limite).limit(400).get()
                .addOnSuccessListener { r ->
                    if (r.isEmpty) return@addOnSuccessListener
                    val lote = db.batch(); r.documents.forEach { lote.delete(it.reference) }; lote.commit()
                }
        }, {})
    }

    // ---- guardado só neste celular (sem Firebase) ----
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("leitor", Context.MODE_PRIVATE)

    private fun locais(ctx: Context): List<Bipe> {
        val a = JSONArray(prefs(ctx).getString("enviados", "[]"))
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Bipe(o.getString("t"), o.getString("d"), o.getString("dia"), o.getLong("h"), o.getString("p"), o.optBoolean("hoje"))
        }
    }

    private fun salvarLocais(ctx: Context, l: List<Bipe>) {
        val a = JSONArray()
        l.forEach { a.put(JSONObject().put("t", it.tbr).put("d", it.distrito).put("dia", it.dia).put("h", it.hora).put("p", it.perfil).put("hoje", it.hoje)) }
        prefs(ctx).edit().putString("enviados", a.toString()).apply()
    }
}
