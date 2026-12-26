package dev.sentinela.core.assistant

import dev.sentinela.core.RiskLevel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class AlertRecord(val time: Long, val kind: String, val level: RiskLevel, val codes: List<String>, val reason: String)

/** Tudo que o assistente sabe sobre o aparelho. Não inclui o conteúdo de nenhuma mensagem. */
data class DeviceFacts(
    val alerts: List<AlertRecord>, val checksByDay: Map<LocalDate, Int>, val linkGuard: Boolean, val messageGuard: Boolean,
    val riskyApps: List<String>, val freeBytes: Long, val totalBytes: Long,
    /** Apps que mais enviaram dados fora da tela, já formatados; null sem autorização. */
    val uploads: List<String>? = null,
)

/** Relatório calculado por código. O LLM nunca escreve os números. */
class ReportBuilder(private val kb: KnowledgeBase, private val zone: ZoneId = ZoneId.systemDefault()) {
    fun build(f: DeviceFacts, days: Int, now: Instant = Instant.now()): String {
        val today = now.atZone(zone).toLocalDate(); val start = today.minusDays(days - 1L)
        val alerts = f.alerts.filter { it.time.date() in start..today }
        val checks = f.checksByDay.filterKeys { it in start..today }.values.sum()
        return buildString {
            appendLine("RELATÓRIO DE SEGURANÇA")
            appendLine("Período: ${start.format(D)} a ${today.format(D)}")
            appendLine(); appendLine("RESUMO")
            appendLine("• Itens verificados: $checks")
            appendLine("• Alertas: ${alerts.size} (${alerts.count { it.level == RiskLevel.DANGEROUS }} de provável golpe e ${alerts.count { it.level == RiskLevel.SUSPICIOUS }} suspeitos)")
            if (alerts.isNotEmpty()) {
                appendLine(); appendLine("ONDE APARECERAM"); counts(alerts.map { it.kind }).forEach { appendLine("• ${it.key}: ${it.value}") }
                val tactics = counts(alerts.flatMap { it.codes }.mapNotNull(TACTIC::get))
                if (tactics.isNotEmpty()) { appendLine(); appendLine("TÁTICAS MAIS USADAS"); tactics.take(5).forEach { appendLine("• ${it.key}: ${it.value}") } }
                appendLine(); appendLine("ÚLTIMOS ALERTAS")
                alerts.sortedByDescending { it.time }.take(5).forEach { appendLine("• ${it.time.date().format(D)}, ${it.kind}: ${it.reason}") }
            }
            appendLine(); appendLine("PROTEÇÃO")
            appendLine("• Guarda de links: ${on(f.linkGuard)}"); appendLine("• Guarda de mensagens: ${on(f.messageGuard)}")
            appendLine("• Apps com perfil de risco: ${if (f.riskyApps.isEmpty()) "nenhum visível" else f.riskyApps.joinToString()}")
            f.uploads?.let { u -> appendLine("• Mais dados enviados fora da tela em 7 dias: ${if (u.isEmpty()) "nenhum relevante" else u.joinToString()}") }
            appendLine("• Espaço livre: ${"%.1f".format(f.freeBytes / 1e9)} de ${"%.1f".format(f.totalBytes / 1e9)} GB")
            appendLine(); appendLine("O QUE FAZER")
            val todo = buildList {
                if (!f.linkGuard) add("Ative a guarda de links na tela inicial.")
                if (!f.messageGuard) add("Ative a guarda de mensagens na tela inicial.")
                if (f.riskyApps.isNotEmpty()) add("Reveja os apps com perfil de risco na aba Apps.")
                counts(alerts.flatMap { it.codes }.mapNotNull(GUIDE::get)).take(2).forEach { add("${kb[it.key].title}: ${kb[it.key].body.lineSequence().first()}") }
                if (isEmpty()) add("Nada urgente. Continue desconfiando de pressa, segredo e pedidos de dinheiro.")
            }
            todo.forEach { appendLine("• $it") }
            appendLine(); append("Gerado no próprio aparelho. Falta de alerta não garante segurança.")
        }
    }

    private fun Long.date() = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()
    private fun on(b: Boolean) = if (b) "ativa" else "desligada"
    private fun counts(l: List<String>) = l.groupingBy { it }.eachCount().entries.sortedWith(compareBy({ -it.value }, { it.key }))

    companion object {
        private val D = DateTimeFormatter.ofPattern("dd/MM/yyyy")
        val TACTIC = mapOf(
            "NEW_NUMBER" to "Número novo", "MONEY_REQUEST" to "Pedido de dinheiro", "SECRECY" to "Pedido de segredo", "CREDENTIAL" to "Pedido de senha ou código", "THREAT" to "Ameaça", "URGENCY" to "Pressa",
            "PRIZE" to "Prêmio falso", "ADVANCE_FEE" to "Taxa adiantada", "EASY_MONEY" to "Lucro fácil", "FAKE_JOB" to "Vaga falsa", "REMOTE_ACCESS" to "Acesso remoto", "BANK_IMPERSONATION" to "Falsa central do banco",
            "CARD_PICKUP" to "Motoboy do cartão", "SEXTORTION" to "Chantagem", "EMERGENCY" to "Falsa emergência", "BRAND" to "Imitação de marca", "TYPOSQUAT" to "Endereço parecido", "HOMOGLYPH" to "Endereço parecido",
            "BAD_LINK" to "Link suspeito", "SHORTENER" to "Link encurtado", "APP_DOWNLOAD" to "App fora da loja", "PIX_CRC" to "Pix alterado",
        )
        val GUIDE = mapOf(
            "NEW_NUMBER" to "falso-parente", "SECRECY" to "falso-parente", "CREDENTIAL" to "senha", "PRIZE" to "premio", "ADVANCE_FEE" to "emprestimo", "EASY_MONEY" to "investimento", "FAKE_JOB" to "emprego",
            "REMOTE_ACCESS" to "acesso-remoto", "BANK_IMPERSONATION" to "falsa-central", "CARD_PICKUP" to "motoboy", "SEXTORTION" to "chantagem", "EMERGENCY" to "sequestro", "BRAND" to "link", "TYPOSQUAT" to "link",
            "HOMOGLYPH" to "link", "BAD_LINK" to "link", "SHORTENER" to "link", "APP_DOWNLOAD" to "app-perigoso", "PIX_CRC" to "qr", "KNOWN_PHISHING" to "link", "KNOWN_SPY" to "espiao", "KNOWN_FILE" to "espiao", "SPY_PROFILE" to "espiao", "MINER" to "mineracao", "BUSY" to "mineracao", "ADS" to "adware", "DROPPER" to "app-perigoso", "APP_AI" to "app-perigoso", "SIDELOADED" to "app-perigoso", "MONEY_REQUEST" to "falso-parente",
        )
    }
}
