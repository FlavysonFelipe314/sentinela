package dev.sentinela.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import dev.sentinela.core.apps.ScanPlan
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.sentinela.core.RiskLevel
import java.util.concurrent.Executors

/** Lê a notificação em memória, analisa e descarta. O texto não é salvo em lugar nenhum. */
class MessageGuardService : NotificationListenerService() {
    private val worker = Executors.newSingleThreadExecutor()
    private val seen = object : LinkedHashMap<Int, Unit>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Unit>) = size > 200
    }

    private val installs = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { val pkg = i.data?.schemeSpecificPart ?: return; worker.execute { runCatching { if (AppWatch.plan(this@MessageGuardService).mode != ScanPlan.Mode.MANUAL) AppWatch.check(this@MessageGuardService, pkg, installed = !i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) } } }
    }

    override fun onCreate() {
        super.onCreate()
        OnlineLink.loadOnce(this); AppWatch.schedule(this)
        registerReceiver(installs, IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") })
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val n = sbn.notification
        if (sbn.packageName == packageName || sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (!shouldRead(sbn.packageName, n)) return
        val text = textOf(n)
        if (text.length < 12) return
        val app = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString() }.getOrDefault("outro app")
        worker.execute { inspect(text, app) }
    }

    /** Promoção do Magalu é a própria loja falando; golpe chega por conversa, SMS, e-mail, navegador ou app de fora da loja. */
    private fun shouldRead(pkg: String, n: Notification): Boolean {
        val conversation = n.category in setOf(Notification.CATEGORY_MESSAGE, Notification.CATEGORY_EMAIL, Notification.CATEGORY_SOCIAL) || n.extras.containsKey(Notification.EXTRA_MESSAGES)
        return reads(pkg, conversation, trusted = AppAudit(this).isTrusted(pkg))
    }

    override fun onDestroy() { unregisterReceiver(installs); worker.shutdown(); super.onDestroy() }

    internal fun inspect(text: String, app: String) {
        if (seen.put(text.hashCode(), Unit) != null) return
        val v = Guard.get(this).messages.analyze(text).verdict
        AlertLog(this).countCheck()
        if (v.level == RiskLevel.SAFE) return
        AlertLog(this).add("Mensagem ($app)", v)
        alert(v.level, app, v.reasons.take(3).joinToString("\n") { "• ${it.message}" })
    }

    private fun alert(level: RiskLevel, app: String, body: String) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Alertas de golpe", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val title = if (level == RiskLevel.DANGEROUS) "Provável golpe no $app" else "Desconfie desta mensagem no $app"
        nm.notify(body.hashCode(), Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_shield).setContentTitle(title)
            .setContentText(body.lineSequence().first()).setStyle(Notification.BigTextStyle().bigText(body)).setContentIntent(open).setAutoCancel(true).build())
    }

    companion object {
        const val CHANNEL = "scam_alerts"

        /** Apps que trazem mensagens de terceiros, mesmo quando não informam a categoria da notificação. */
        private val CARRIERS = Regex("whatsapp|telegram|messag|messenger|\\.mms|\\.sms|\\bsms|signal|instagram|facebook|discord|skype|viber|gmail|android\\.gm$|\\.mail|outlook|email|chrome|browser|firefox|opera|brave|\\.emmx|olx|linkedin|tinder|snapchat|\\.line\\.|musically|trill|twitter")

        internal fun reads(pkg: String, conversation: Boolean, trusted: Boolean) = !trusted || conversation || CARRIERS.containsMatchIn(pkg)

        internal fun textOf(n: Notification): String {
            val e = n.extras
            @Suppress("DEPRECATION")
            val last = e.getParcelableArray(Notification.EXTRA_MESSAGES)?.let(Notification.MessagingStyle.Message::getMessagesFromBundleArray)?.lastOrNull()?.text
            return (last ?: e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT) ?: "").toString()
        }
    }
}
