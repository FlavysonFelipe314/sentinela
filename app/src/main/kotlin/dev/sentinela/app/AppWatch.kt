package dev.sentinela.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import dev.sentinela.core.RiskLevel
import dev.sentinela.core.apps.ScanPlan
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Avisa quando um app instalado ganha perfil perigoso: na instalação e nos horários escolhidos, pois muitos só se escondem depois. */
object AppWatch {
    private const val CHANNEL = "app_alerts"

    @Synchronized fun check(context: Context, only: String? = null, installed: Boolean = false) {
        val prefs = context.getSharedPreferences("watch", Context.MODE_PRIVATE)
        // Instalação nova (não atualização): vale avisar de novo, mesmo que a pessoa já tenha removido este app antes.
        val known = prefs.getStringSet("told", emptySet())!!.filter { !installed || !it.startsWith("$only:") }.toSet()
        val found = AppAudit(context).scan(only)
        val risky = found.filter { it.verdict.level == RiskLevel.DANGEROUS || (only != null && it.verdict.level != RiskLevel.SAFE) }
        val fresh = risky.filter { key(it) !in known }
        fresh.forEach { f -> AlertLog(context).add("App (${f.label})", f.verdict); notify(context, f) }
        prefs.edit().putStringSet("told", (if (only == null) known.filter { k -> found.any { k.startsWith(it.packageName + ":") } }.toSet() else known) + fresh.map(::key)).apply()
    }

    /** Se o risco aumentar depois do primeiro aviso, avisa de novo. */
    private fun key(f: AppAudit.Finding) = "${f.packageName}:${f.verdict.level}"

    private fun notify(c: Context, f: AppAudit.Finding) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Alertas de apps", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java).setAction(MainActivity.ACTION_AUDIT), PendingIntent.FLAG_IMMUTABLE)
        val body = f.verdict.reasons.take(3).joinToString("\n") { "• ${it.message}" }
        nm.notify(f.packageName.hashCode(), Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_shield).setContentTitle(if (f.verdict.level == RiskLevel.DANGEROUS) "App perigoso: ${f.label}" else "Confira este app: ${f.label}")
            .setContentText(body.lineSequence().first()).setStyle(Notification.BigTextStyle().bigText(body)).setContentIntent(open).setAutoCancel(true).build())
    }

    fun plan(c: Context): ScanPlan = prefs(c).run { ScanPlan(ScanPlan.Mode.entries.firstOrNull { it.name == getString("mode", null) } ?: ScanPlan.Mode.ALWAYS,
        getStringSet("periods", null)?.mapNotNull { p -> ScanPlan.Period.entries.firstOrNull { it.name == p } }?.toSet() ?: ScanPlan().periods) }

    fun setPlan(c: Context, p: ScanPlan) { prefs(c).edit().putString("mode", p.mode.name).putStringSet("periods", p.periods.map { it.name }.toSet()).apply(); schedule(c) }

    private fun prefs(c: Context) = c.getSharedPreferences("plan", Context.MODE_PRIVATE)

    /** 15 minutos é o mínimo que o Android permite. O trabalho decide na hora se é o momento escolhido. */
    fun schedule(c: Context) {
        val jobs = c.getSystemService(JobScheduler::class.java); val manual = plan(c).mode == ScanPlan.Mode.MANUAL
        if (manual) jobs.cancel(1)
        else if (jobs.getPendingJob(1)?.intervalMillis != EVERY) jobs.schedule(JobInfo.Builder(1, ComponentName(c, AuditJob::class.java)).setPeriodic(EVERY).setRequiresBatteryNotLow(true).setPersisted(true).build())
    }

    private const val EVERY = 15 * 60_000L

    fun runIfDue(c: Context) {
        fun at(ms: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())
        if (plan(c).due(at(System.currentTimeMillis()), AppAudit(c).last()?.let { at(it.first) })) check(c)
    }
}

class AuditJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        Thread { runCatching { AppWatch.runIfDue(this) }; jobFinished(p, false) }.start(); return true
    }
    override fun onStopJob(p: JobParameters) = false
}
