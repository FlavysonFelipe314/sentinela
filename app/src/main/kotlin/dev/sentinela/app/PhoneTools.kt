package dev.sentinela.app

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import dev.sentinela.core.RiskLevel
import dev.sentinela.core.Verdict
import dev.sentinela.core.assistant.Redactor

/**
 * O que a IA pode consultar no celular. Tudo só lê: nada aqui apaga, instala, envia ou muda configuração.
 * A lista que a IA enxerga está em chat-tools.json; um teste garante que as duas combinam.
 */
class PhoneTools(private val context: Context, private val guard: Guard, private val protection: () -> Protection) {
    private val pm = context.packageManager
    private val audit = AppAudit(context)

    /** [said] é a fala original: se a IA pedir para analisar o trecho mascarado, a análise usa o texto inteiro. */
    fun run(name: String, args: Map<String, String>, said: String): String = when (name) {
        "checar_apps" -> apps()
        "detalhes_do_app" -> details(args["nome"].orEmpty())
        "apps_recentes" -> recent(days(args))
        "acessos_especiais" -> access()
        "ver_envio_de_dados" -> audit.topUploads()?.let { if (it.isEmpty()) "Nenhum app enviou uma quantidade relevante em 7 dias." else it.joinToString("; ") + ". Enviar bastante é normal em backup de fotos e mensagens." }
            ?: "Sem autorização para ver isso. A pessoa autoriza na aba Apps, no botão Autorizar."
        "estado_do_aparelho" -> device()
        "ver_alertas" -> alerts(days(args))
        "ver_protecao" -> protection().let { "Guarda de links ${on(it.links)}, guarda de mensagens ${on(it.messages)}, verificação automática de apps ${on(it.apps)}. Dá para ligar na aba Início." }
        "analisar_mensagem" -> args["texto"].orEmpty().let { t -> describe(guard.messages.analyze(if (t.isNotBlank() && Redactor.mask(said).contains(t.trim().take(40))) said else t).verdict) }
        "analisar_link" -> args["link"].orEmpty().let { if (it.isBlank()) "Faltou o link." else describe(Guard.urls.analyze(if ("://" in it) it else "https://$it").verdict) }
        "buscar_guia" -> guard.assistant.find(args["assunto"].orEmpty()).take(2).joinToString("\n\n") { "${it.title}\n${it.body}" }.ifEmpty { "Nenhum guia trata disso." }
        else -> "Ferramenta desconhecida."
    }

    private fun apps(): String {
        val f = audit.scan(); val n = audit.last()?.second ?: 0
        if (f.isEmpty()) return "$n apps verificados agora. Nenhum que eu consigo ver tem perfil de risco. Um app bem escondido pode escapar."
        return "$n apps verificados agora.\n" + f.take(6).joinToString("\n") { "${if (it.verdict.level == RiskLevel.DANGEROUS) "PERIGOSO" else "Vale conferir (pode ser legítimo)"}: ${it.label.safe()}. ${reasons(it.verdict)}" } + if (f.size > 6) "\nE mais ${f.size - 6}, na aba Apps." else ""
    }

    private fun details(name: String): String {
        val want = fold(name).trim(); if (want.length < 2) return "Faltou o nome do app."
        val all = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS).map { it to label(it) }
        val (p, label) = all.firstOrNull { fold(it.second) == want } ?: all.filter { want in fold(it.second) }.minByOrNull { it.second.length } ?: return "Não achei um app com esse nome neste celular."
        val can = p.requestedPermissions.orEmpty().filterIndexed { i, _ -> p.requestedPermissionsFlags!![i] and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0 }.mapNotNull(CAN::get).distinct()
        val special = listOfNotNull("lê e toca na tela".takeIf { p.packageName in readers() }, "lê notificações".takeIf { p.packageName in listeners() }, "administra o aparelho".takeIf { p.packageName in admins() })
        val found = if (p.isSystem()) null else audit.scan(p.packageName).firstOrNull()
        return "$label: ${origin(p)}, instalado há ${ago(p.firstInstallTime)}, atualizado há ${ago(p.lastUpdateTime)}.\nPermissões que ele já tem: ${(can + special).ifEmpty { listOf("nenhuma sensível") }.joinToString()}.\n" +
            (found?.let { "Análise: ${describe(it.verdict)}" } ?: "Análise: sem sinais de risco.")
    }

    private fun recent(days: Int): String {
        val since = System.currentTimeMillis() - days * DAY
        val new = pm.getInstalledPackages(0).filter { !it.isSystem() && it.packageName != context.packageName && it.lastUpdateTime >= since }.sortedByDescending { it.firstInstallTime }
        if (new.isEmpty()) return "Nenhum app foi instalado ou atualizado nos últimos $days dias."
        return new.take(15).joinToString("; ") { "${label(it)}, ${if (it.firstInstallTime >= since) "instalado há ${ago(it.firstInstallTime)}" else "só atualizado"}, ${origin(it)}" } + if (new.size > 15) "; e mais ${new.size - 15}." else "."
    }

    private fun access(): String {
        fun names(p: Set<String>) = p.mapNotNull { runCatching { pm.getPackageInfo(it, 0) }.getOrNull() }.filter { !it.isSystem() }.joinToString { if (it.packageName == context.packageName) "Sentinela (este app)" else "${label(it)} (${origin(it)})" }.ifEmpty { "nenhum além dos do sistema" }
        return "Leem e tocam na tela: ${names(readers())}. Leem notificações: ${names(listeners())}. Administram o aparelho: ${names(admins())}."
    }

    private fun device(): String {
        val b = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val heat = (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10; val ram = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }; val disk = audit.storage()
        return listOf(
            "Bateria ${b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)}%, $heat °C (${if (heat >= 42) "quente" else "normal"})" + if (b?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0) in listOf(BatteryManager.BATTERY_HEALTH_DEAD, BatteryManager.BATTERY_HEALTH_OVERHEAT)) ", com sinal de defeito ou superaquecimento" else "",
            "Espaço livre %.1f de %.0f GB".format(disk.freeBytes / 1e9, disk.totalBytes / 1e9) + if (disk.freeBytes < disk.totalBytes / 10) " (pouco)" else "",
            "Memória livre %.1f de %.1f GB".format(ram.availMem / 1e9, ram.totalMem / 1e9) + if (ram.lowMemory) " (no limite)" else "",
            "Ligado sem reiniciar há ${SystemClock.elapsedRealtime() / DAY} dias",
            "Android ${Build.VERSION.RELEASE}, correção de segurança de ${Build.VERSION.SECURITY_PATCH.ifEmpty { "data desconhecida" }}; hoje é ${java.time.LocalDate.now()}",
            "Depuração USB ${on(Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1)}",
        ).joinToString(". ") + "."
    }

    private fun alerts(days: Int): String {
        val a = AlertLog(context).all().filter { it.time >= System.currentTimeMillis() - days * DAY }.sortedByDescending { it.time }
        return if (a.isEmpty()) "Nenhum alerta nos últimos $days dias." else "${a.size} em $days dias. " + a.take(6).joinToString(" ") { "${it.kind}, há ${ago(it.time)}: ${it.reason}" }
    }

    private fun readers() = context.getSystemService(AccessibilityManager::class.java).getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).mapNotNull { it.resolveInfo?.serviceInfo?.packageName }.toSet()
    private fun listeners() = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty().split(':').map { it.substringBefore('/') }.filter { it.isNotEmpty() }.toSet()
    private fun admins() = context.getSystemService(DevicePolicyManager::class.java).activeAdmins.orEmpty().map { it.packageName }.toSet()
    private fun label(p: PackageInfo) = (p.applicationInfo?.loadLabel(pm)?.toString() ?: p.packageName).safe()
    private fun PackageInfo.isSystem() = applicationInfo?.run { flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0 } == true
    private fun origin(p: PackageInfo) = if (p.isSystem()) "veio com o celular" else if (audit.isTrusted(p.packageName)) "loja oficial" else "fora da loja"

    companion object {
        private const val DAY = 86_400_000L
        private val CAN = mapOf(
            Manifest.permission.CAMERA to "câmera", Manifest.permission.RECORD_AUDIO to "microfone", Manifest.permission.READ_SMS to "ler SMS", Manifest.permission.RECEIVE_SMS to "receber SMS", Manifest.permission.SEND_SMS to "enviar SMS",
            Manifest.permission.ACCESS_FINE_LOCATION to "localização exata", Manifest.permission.ACCESS_COARSE_LOCATION to "localização aproximada", Manifest.permission.ACCESS_BACKGROUND_LOCATION to "localização o tempo todo",
            Manifest.permission.READ_CONTACTS to "contatos", Manifest.permission.READ_CALL_LOG to "histórico de ligações", Manifest.permission.READ_PHONE_STATE to "dados do telefone", Manifest.permission.CALL_PHONE to "fazer ligações",
            Manifest.permission.READ_EXTERNAL_STORAGE to "arquivos", "android.permission.READ_MEDIA_IMAGES" to "fotos", "android.permission.READ_MEDIA_VIDEO" to "vídeos",
        )

        /** Nome de app é escolhido por quem fez o app: curto e em uma linha, para não virar uma ordem para a IA. */
        internal fun String.safe() = replace(Regex("[\\s\\p{Cntrl}]+"), " ").trim().take(40)
        private fun fold(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        private fun on(b: Boolean) = if (b) "ligada" else "desligada"
        private fun days(a: Map<String, String>) = (a["dias"]?.filter { it.isDigit() }?.take(4)?.toIntOrNull() ?: 7).coerceIn(1, 90)
        private fun ago(t: Long) = ((System.currentTimeMillis() - t) / DAY).let { if (it < 1) "menos de 1 dia" else if (it == 1L) "1 dia" else "$it dias" }
        private fun reasons(v: Verdict) = v.reasons.take(4).joinToString(" ") { it.message }
        fun describe(v: Verdict) = when (v.level) { RiskLevel.DANGEROUS -> "PERIGOSO. "; RiskLevel.SUSPICIOUS -> "Suspeito. "; RiskLevel.SAFE -> "Sem sinais de golpe, o que não garante que seja verdadeiro. " } + reasons(v)
    }
}
