package dev.sentinela.app

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import dev.sentinela.core.Knowledge
import dev.sentinela.core.PhishingList
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Estado do seletor "Proteção online". */
data class OnlineState(val enabled: Boolean = false, val listTime: Long = 0, val sites: Int = 0, val error: String? = null)

/**
 * O único arquivo do app que usa a internet, e só com o seletor ligado (um teste garante as duas coisas).
 * Só baixa a lista de golpes, de um endereço fixo. Nenhum dado da pessoa entra em um pedido.
 */
class OnlineLink(private val context: Context) {
    private val prefs = context.getSharedPreferences("online", Context.MODE_PRIVATE)
    private val jobs get() = context.getSystemService(JobScheduler::class.java)

    enum class Command { STATUS, ENABLE, DISABLE, UPDATE }

    val enabled get() = prefs.getBoolean("on", false)

    /** Chamar fora da thread principal. */
    fun send(c: Command): OnlineState {
        when (c) {
            Command.STATUS -> {}
            Command.ENABLE -> { prefs.edit().putBoolean("on", true).apply(); job(DAILY) { setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setPeriodic(24 * 3_600_000L) }; now() }
            Command.DISABLE -> { prefs.edit().clear().apply(); jobs.cancel(DAILY); jobs.cancel(NOW); listFile(context).delete(); Knowledge.shared.recentPhishing = null }
            Command.UPDATE -> if (enabled) now()
        }
        return OnlineState(enabled, prefs.getLong("time", 0), Knowledge.shared.recentPhishing?.size ?: 0, prefs.getString("error", null))
    }

    private fun now() = job(NOW) { setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setOverrideDeadline(0) }
    private fun job(id: Int, how: JobInfo.Builder.() -> JobInfo.Builder) { jobs.schedule(JobInfo.Builder(id, ComponentName(context, UpdateJob::class.java)).how().build()) }

    /** Um por vez: ao ligar, a atualização imediata e a diária podem começar juntas. */
    fun fetch() = synchronized(LOCK) {
        if (!enabled) return@synchronized
        val error = try {
            val c = (URL(LIST).openConnection() as HttpURLConnection).apply { connectTimeout = 20_000; readTimeout = 30_000; setRequestProperty("User-Agent", "Sentinela") }
            val data = try { if (c.responseCode != 200) throw IOException("resposta ${c.responseCode}"); limited(c.inputStream, MAX_LIST).use(PhishingList::parse) } finally { c.disconnect() }
            if (data == null) "A lista recebida não parecia válida e foi recusada." else {
                val part = File(context.noBackupFilesDir, "phishing.part"); part.writeBytes(data)
                if (enabled && part.renameTo(listFile(context))) { Knowledge.shared.recentPhishing = PhishingList.load(data); prefs.edit().putLong("time", System.currentTimeMillis()).apply() }
                null
            }
        } catch (e: Exception) { Log.w("Sentinela", "Lista não atualizada", e); "A última atualização falhou." }
        if (enabled) prefs.edit().putString("error", error).apply()
    }

    companion object {
        // Publicada duas vezes ao dia para uso automático em bloqueadores. CC BY-SA 4.0.
        private const val LIST = "https://malware-filter.gitlab.io/malware-filter/phishing-filter-domains.txt"
        private const val DAILY = 101; private const val NOW = 102; const val MAX_LIST = 60_000_000L
        private val LOCK = Any(); private var loaded = false
        private fun listFile(c: Context) = File(c.noBackupFilesDir, "phishing.bin")

        internal fun limited(from: InputStream, limit: Long): InputStream = object : FilterInputStream(from) {
            var total = 0L
            override fun read() = super.read().also { if (it >= 0) count(1) }
            override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, len).also { if (it > 0) count(it) }
            fun count(n: Int) { total += n; if (total > limit) throw IOException("arquivo grande demais") }
        }

        /** Uma vez por processo: a checagem de links precisa ser instantânea. */
        @Synchronized fun loadOnce(c: Context) {
            if (!loaded) { loaded = true; listFile(c).takeIf { it.exists() }?.let { f -> runCatching { Knowledge.shared.recentPhishing = PhishingList.load(f.readBytes()) } } }
        }
    }
}

class UpdateJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean { Thread { OnlineLink(this).fetch(); jobFinished(p, false) }.start(); return true }
    override fun onStopJob(p: JobParameters) = false
}
