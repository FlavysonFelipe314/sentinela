package dev.sentinela.app

import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.Process

/** Quanto cada app enviou sem estar na tela. É a contagem do próprio Android: o conteúdo e o destino não são visíveis. */
class DataUsage(private val context: Context) {
    fun allowed(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Bytes enviados em segundo plano por pacote nos últimos [DAYS] dias; null sem autorização. */
    fun sentInBackground(now: Long = System.currentTimeMillis()): Map<String, Long>? {
        if (!allowed()) return null
        val stats = context.getSystemService(NetworkStatsManager::class.java); val sent = HashMap<Int, Long>()
        @Suppress("DEPRECATION")
        for (type in listOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) runCatching {
            stats.querySummary(type, null, now - DAYS * 86_400_000L, now).use { s ->
                val b = NetworkStats.Bucket()
                while (s.hasNextBucket()) { s.getNextBucket(b); if (b.state != NetworkStats.Bucket.STATE_FOREGROUND) sent.merge(b.uid, b.txBytes, Long::plus) }
            }
        }
        return sent.filterKeys { it >= Process.FIRST_APPLICATION_UID }.entries.mapNotNull { (uid, bytes) -> context.packageManager.getPackagesForUid(uid)?.firstOrNull()?.let { it to bytes } }.toMap()
    }

    /** Tempo em serviço nas últimas 24 h de apps que quase não apareceram na tela. O Android não mostra o uso de processador por app. */
    fun hiddenWork(now: Long = System.currentTimeMillis()): Map<String, Long>? {
        if (!allowed() || Build.VERSION.SDK_INT < 29) return null
        return context.getSystemService(UsageStatsManager::class.java).queryAndAggregateUsageStats(now - 86_400_000L, now).filterValues { it.totalTimeVisible < 60_000 }.mapValues { it.value.totalTimeForegroundServiceUsed }
    }

    companion object { const val DAYS = 7 }
}
