package dev.sentinela.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityManager
import dev.sentinela.core.Knowledge
import dev.sentinela.core.KnownSpy
import dev.sentinela.core.Reason
import dev.sentinela.core.RiskLevel
import dev.sentinela.core.Verdict
import dev.sentinela.core.apps.AppAnalyzer
import dev.sentinela.core.apps.SingleRun
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow

/** Procura o perfil de trojans bancários e espiões comuns: fora da loja, escondido, com acessibilidade, SMS ou envio de dados. */
class AppAudit(private val context: Context) {
    data class Finding(val packageName: String, val label: String, val verdict: Verdict)
    /** Andamento da verificação completa. [total] zero: ainda montando a lista. */
    data class Progress(val done: Int = 0, val total: Int = 0, val app: String = "")
    data class Storage(val freeBytes: Long, val totalBytes: Long)

    /** [sent] e [busyMs] vêm de [DataUsage]; [code], da análise do arquivo do app. */
    data class Signals(val fromStore: Boolean, val accessibility: Boolean = false, val hidden: Boolean = false, val disguised: Boolean = false, val admin: Boolean = false, val readsNotifications: Boolean = false, val sent: Long = 0, val busyMs: Long = 0, val spy: KnownSpy? = null, val code: List<Reason> = emptyList())

    fun storage() = StatFs(Environment.getDataDirectory().path).let { Storage(it.availableBytes, it.totalBytes) }

    /** O próprio Sentinela e o auxiliar. Confere a assinatura: um app falso com o mesmo nome continua sendo checado. */
    private fun isOurs(pkg: String) = pkg == context.packageName || context.packageManager.checkSignatures(context.packageName, pkg) == PackageManager.SIGNATURE_MATCH

    /** Todos os apps, ou só [only] quando um app acaba de ser instalado. Tela, conversa e segundo plano dividem a mesma verificação completa. */
    fun scan(only: String? = null): List<Finding> = if (only != null) read(only) else
        full.run { try { read(null) } finally { progress.value = Progress() } }.filter { runCatching { context.packageManager.getPackageInfo(it.packageName, 0) }.isSuccess } // pode ter sido removido durante a espera

    private fun read(only: String?): List<Finding> {
        val pm = context.packageManager
        val accessible = context.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).mapNotNull { it.resolveInfo?.serviceInfo?.packageName }.toSet()
        val admins = context.getSystemService(DevicePolicyManager::class.java).activeAdmins.orEmpty().map { it.packageName }.toSet()
        val listeners = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty().split(':').map { it.substringBefore('/') }.toSet()
        val sent = DataUsage(context).sentInBackground().orEmpty()
        val busy = DataUsage(context).hiddenWork().orEmpty()
        val launchable = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName }.toSet()
        val apps = (only?.let(::listOf) ?: pm.getInstalledPackages(0).map { it.packageName }).filter { !isOurs(it) }
            .mapNotNull { runCatching { pm.getPackageInfo(it, 0) }.getOrNull() }.filter { it.applicationInfo?.run { flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0 } == true }
        val found = apps.mapIndexedNotNull { i, info ->
            val pkg = info.packageName; val app = info.applicationInfo!!; val label = app.loadLabel(pm).toString(); if (only == null) progress.value = Progress(i, apps.size, label); val store = installer(pkg) in STORES
            val verdict = assess(Signals(store, pkg in accessible, pkg !in launchable, SYSTEM_NAME.containsMatchIn(label.trim()), pkg in admins, pkg in listeners, sent[pkg] ?: 0, busy[pkg] ?: 0, Knowledge.shared.spies.find(pkg, certificates(pkg)), code(info, store)))
            Finding(pkg, label, verdict).takeIf { verdict.level != RiskLevel.SAFE }
        }.sortedByDescending { it.verdict.score }
        val bad = found.filter { it.verdict.level == RiskLevel.DANGEROUS }.map { it.packageName }.toSet(); val scan = context.getSharedPreferences("scan", Context.MODE_PRIVATE)
        if (only == null) scan.edit().putLong("time", System.currentTimeMillis()).putInt("apps", apps.size).putInt("rules", RULES).putStringSet("dangers", bad).apply()
        else scan.edit().putStringSet("dangers", scan.getStringSet("dangers", null).orEmpty() - only + bad).apply()
        return found
    }

    /** Análise do código do app. Só refaz quando o app muda, porque ler o APK inteiro é o que mais demora. */
    private fun code(info: PackageInfo, store: Boolean): List<Reason> {
        val cache = context.getSharedPreferences("code", Context.MODE_PRIVATE); val stamp = "$RULES ${info.lastUpdateTime} $store"
        cache.getString(info.packageName, null)?.split('\n')?.takeIf { it[0] == stamp }?.let { l -> return l.drop(1).map { it.split('\t').let { (c, w, m) -> Reason(c, w.toDouble(), m) } } }
        val path = info.applicationInfo?.sourceDir ?: return emptyList()
        val reasons = runCatching { AppAnalyzer.shared.analyze(File(path), store) }.onFailure { Log.w("Sentinela", "Não consegui ler ${info.packageName}", it) }.getOrNull() ?: return emptyList()
        cache.edit().putString(info.packageName, (listOf(stamp) + reasons.map { "${it.code}\t${it.weight}\t${it.message}" }).joinToString("\n")).apply()
        return reasons
    }

    /** Quando e em quantos apps foi a última verificação completa; null se foi feita com regras antigas. */
    fun last(): Pair<Long, Int>? = context.getSharedPreferences("scan", Context.MODE_PRIVATE).run { getLong("time", 0).takeIf { it > 0 && getInt("rules", 0) == RULES }?.let { it to getInt("apps", 0) } }

    /** Apps perigosos já encontrados que continuam instalados. */
    fun dangers(): Int = context.getSharedPreferences("scan", Context.MODE_PRIVATE).getStringSet("dangers", null).orEmpty().count { runCatching { context.packageManager.getPackageInfo(it, 0) }.isSuccess }

    /** Os que mais enviaram dados fora da tela, incluindo apps da loja; null sem autorização. */
    fun topUploads(): List<String>? = DataUsage(context).sentInBackground()?.entries?.filter { it.value >= 10_000_000 && it.key != context.packageName }?.sortedByDescending { it.value }?.take(5)
        ?.map { (pkg, bytes) -> "${runCatching { context.packageManager.run { getApplicationInfo(pkg, 0).loadLabel(this) } }.getOrDefault(pkg)}: ${bytes / 1_000_000} MB" }

    /** SHA-1 dos certificados que assinaram o app. */
    private fun certificates(pkg: String): List<String> = runCatching {
        val pm = context.packageManager
        @Suppress("DEPRECATION")
        val signatures = if (Build.VERSION.SDK_INT >= 28) pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.run { if (hasMultipleSigners()) apkContentsSigners else signingCertificateHistory }
        else pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures
        signatures.orEmpty().map { s -> MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02X".format(it) } }
    }.getOrDefault(emptyList())

    /** Veio de uma loja oficial ou faz parte do sistema. */
    fun isTrusted(pkg: String): Boolean {
        val app = runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.getOrNull() ?: return false
        return app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0 || installer(pkg) in STORES
    }

    @Suppress("DEPRECATION")
    private fun installer(pkg: String): String? = runCatching {
        if (Build.VERSION.SDK_INT >= 30) context.packageManager.getInstallSourceInfo(pkg).installingPackageName else context.packageManager.getInstallerPackageName(pkg)
    }.getOrNull()

    companion object {
        private val full = SingleRun<List<Finding>>()
        val progress = MutableStateFlow(Progress())
        private val STORES = setOf("com.android.vending", "com.sec.android.app.samsungapps", "com.huawei.appmarket", "com.xiaomi.mipicks", "com.xiaomi.market", "com.amazon.venezia", "org.fdroid.fdroid", "com.heytap.market", "com.oppo.market")

        private val SYSTEM_NAME = Regex("^(google play services|serviços do google play|system (update|service)s?|atualização do (sistema|android)|android system|sistema( android)?|configurações|settings|wi-?fi|sync service)$", RegexOption.IGNORE_CASE)
        private const val MUCH_DATA = 50_000_000L
        private const val LONG_WORK = 3 * 3_600_000L
        /** Aumente quando as regras ou o modelo mudarem, para refazer a análise guardada. */
        private const val RULES = 2

        internal fun assess(s: Signals): Verdict = with(s) {
            val r = mutableListOf<Reason>()
            if (spy != null) r += if (spy.stalkerware) Reason("KNOWN_SPY", 0.9, "É um app espião conhecido (${spy.name}). Quem o instalou pode perceber a remoção: pense primeiro na sua segurança.")
                else Reason("KNOWN_WATCHER", 0.45, "É um app de controle ou vigilância conhecido (${spy.name}). Só é normal se você sabe que ele está aí.")
            if (!fromStore) r += Reason("SIDELOADED", AppAnalyzer.SIDELOADED, "Instalado fora de uma loja oficial.")
            if (accessibility) r += Reason("ACCESSIBILITY", 0.4, "Tem acessibilidade ativa: consegue ler a tela e tocar por você.")
            if (!fromStore) {
                if (hidden) r += Reason("HIDDEN", 0.4, "Está escondido: não tem ícone na lista de apps.")
                if (disguised) r += Reason("DISGUISED", 0.45, "Usa nome de app do sistema, mas não faz parte dele.")
                if (admin) r += Reason("ADMIN", 0.3, "É administrador do aparelho e pode dificultar a desinstalação.")
                if (readsNotifications) r += Reason("NOTIFICATIONS", 0.3, "Consegue ler suas notificações, inclusive mensagens.")
                if (sent >= MUCH_DATA) r += Reason("UPLOAD", if (hidden) 0.5 else 0.25, "Enviou ${sent / 1_000_000} MB sem estar na tela nos últimos ${DataUsage.DAYS} dias.")
                if (busyMs >= LONG_WORK) r += Reason("BUSY", if (hidden) 0.5 else 0.25, "Trabalhou ${busyMs / 3_600_000} h sem aparecer na tela nas últimas 24 h.")
            }
            r += code.filter { c -> c.code != "WANTS_ACCESSIBILITY" || !accessibility }
            AppAnalyzer.verdict(r)
        }
    }
}
