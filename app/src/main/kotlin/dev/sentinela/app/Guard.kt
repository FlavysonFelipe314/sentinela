package dev.sentinela.app

import android.content.Context
import androidx.core.content.edit
import dev.sentinela.core.MessageAnalyzer
import dev.sentinela.core.NeuralHead
import dev.sentinela.core.QrAnalyzer
import dev.sentinela.core.RiskLevel
import dev.sentinela.core.UrlAnalyzer
import dev.sentinela.core.assistant.AlertRecord
import dev.sentinela.core.assistant.Assistant
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/** Ponto único de acesso ao motor. Tudo roda no aparelho. */
class Guard private constructor(context: Context) {
    val encoder = OnnxEncoder(context)
    val messages = MessageAnalyzer(urls = urls, neural = { t -> encoder.embed(t)?.let(NeuralHead.default::probability) })
    val qr = QrAnalyzer(urls, messages)
    val assistant = Assistant(messages, encoder = encoder)

    companion object {
        /** Links não usam a rede neural: a checagem precisa ser instantânea. */
        val urls by lazy { UrlAnalyzer() }
        @Volatile private var instance: Guard? = null
        fun get(context: Context): Guard = instance ?: synchronized(this) { instance ?: Guard(context.applicationContext).also { instance = it } }
    }
}

/** Histórico local. Guarda o tipo e o motivo de cada alerta e quantos itens foram verificados, nunca o conteúdo. */
class AlertLog(context: Context) {
    private val prefs = context.getSharedPreferences("alerts", Context.MODE_PRIVATE)

    fun all(): List<AlertRecord> = JSONArray(prefs.getString(KEY, "[]")).let { a ->
        List(a.length()) { i ->
            a.getJSONObject(i).run { AlertRecord(getLong("t"), getString("k"), RiskLevel.valueOf(getString("l")), optString("c").split(',').filter { it.isNotEmpty() }, getString("r")) }
        }
    }

    fun add(kind: String, v: dev.sentinela.core.Verdict) = synchronized(LOCK) {
        val now = AlertRecord(System.currentTimeMillis(), kind, v.level, v.reasons.map { it.code }, v.reasons.first().message)
        val json = JSONArray((listOf(now) + all()).take(MAX).map { JSONObject().put("t", it.time).put("k", it.kind).put("l", it.level.name).put("c", it.codes.joinToString(",")).put("r", it.reason) })
        prefs.edit { putString(KEY, json.toString()) }
    }

    fun countCheck() = synchronized(LOCK) {
        val today = LocalDate.now()
        val days = (checks() + (today to (checks()[today] ?: 0) + 1)).filterKeys { it > today.minusDays(400) }
        prefs.edit { putString(CHECKS, JSONObject(days.mapKeys { it.key.toString() }).toString()) }
    }

    fun checks(): Map<LocalDate, Int> = JSONObject(prefs.getString(CHECKS, "{}")!!).let { o -> o.keys().asSequence().associate { LocalDate.parse(it) to o.getInt(it) } }

    fun clear() = prefs.edit { remove(KEY).remove(CHECKS) }

    private companion object { const val KEY = "log"; const val CHECKS = "checks"; const val MAX = 500; val LOCK = Any() }
}
