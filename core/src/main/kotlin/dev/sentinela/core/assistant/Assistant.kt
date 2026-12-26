package dev.sentinela.core.assistant

import dev.sentinela.core.HashedFeatures
import dev.sentinela.core.IntentHead
import dev.sentinela.core.MessageAnalyzer
import dev.sentinela.core.RiskLevel
import dev.sentinela.core.TextEncoder
import dev.sentinela.core.Verdict
import java.time.Instant

data class Turn(val question: String, val answer: String)

/** [related] são outros guias prováveis. [chat] indica que o LLM opcional pode responder, apoiado em [guide];
 * [checked] indica que [text] traz o resultado de uma checagem, que o LLM deve explicar sem substituir. */
data class Draft(val text: String, val sources: List<String>, val related: List<Guide> = emptyList(), val level: RiskLevel? = null, val chat: Boolean = false, val guide: Guide? = null, val checked: Boolean = false)

/**
 * Conversa com busca na base de conhecimento (RAG). A rede neural entende a pergunta e escolhe o guia;
 * veredito, números e textos vêm sempre do código e de guias revisados.
 *
 * Com a conversa online ligada, quem escreve é o LLM, apoiado em [find], [pasted] e nas ferramentas do celular.
 * Sem ela, ou sem internet, vale a resposta de [draft].
 */
class Assistant(private val messages: MessageAnalyzer, private val kb: KnowledgeBase = KnowledgeBase(), private val reports: ReportBuilder = ReportBuilder(kb), private val encoder: TextEncoder? = null) {

    fun draft(question: String, history: List<Turn>, facts: () -> DeviceFacts, now: Instant = Instant.now()): Draft {
        val q = question.trim().take(2_000)
        val f = HashedFeatures.fold(q)
        if (q.isEmpty()) return Draft("Escreva sua dúvida ou cole uma mensagem suspeita.", emptyList())
        smallTalk(f)?.let { return Draft(it, emptyList()) }
        report(q, facts, now)?.let { return it }

        val links = messages.analyze(q).links
        // Quem descreve o próprio celular quer uma checagem, mesmo em texto longo e sem ponto de interrogação.
        val symptoms = SYMPTOMS.filter { it.first.containsMatchIn(f) }.map { it.second }
        if (links.isEmpty() && OWN_DEVICE.containsMatchIn(f) && (symptoms.isNotEmpty() || INFECTED.containsMatchIn(f))) return aboutApps(facts(), symptoms)
        pasted(q)?.let { return aboutMessage(q, it) }
        if (INFECTED.containsMatchIn(f)) return aboutApps(facts())
        if (STATUS.containsMatchIn(f)) return aboutDevice(facts(), days(f), now)

        // Pergunta curta de continuação ("e se eu já paguei?") herda o assunto anterior.
        val last = history.lastOrNull()
        var found = find(q)
        if (last != null && KnowledgeBase.stems(q).size <= 3) find("$q ${last.question}").ifEmpty { null }?.let { found = it }
        if (found.isEmpty()) return Draft("Não tenho informação confiável sobre isso. Posso ajudar com golpes, links, Pix, contas invadidas, celular roubado e com o relatório do seu aparelho.", emptyList(), chat = true)
        return Draft(found.first().body, listOf(found.first().title), found.drop(1), chat = true, guide = found.first())
    }

    /** Relatório pedido em [question], com números calculados pelo código; null se ela não pede um. */
    fun report(question: String, facts: () -> DeviceFacts, now: Instant = Instant.now()): Draft? {
        val f = HashedFeatures.fold(question)
        return if (REPORT.containsMatchIn(f)) Draft(reports.build(facts(), days(f), now), listOf("Histórico do aparelho")) else null
    }

    /** Veredito se [question] parece uma mensagem recebida, colada para checar; null se é a pessoa falando. */
    fun pasted(question: String): Verdict? {
        val f = HashedFeatures.fold(question); val r = messages.analyze(question)
        return r.verdict.takeIf { r.links.isNotEmpty() || (question.length >= 60 && !ASKING.containsMatchIn(f) && !TELLING.containsMatchIn(f)) }
    }

    /** Guias mais prováveis, do melhor para o pior; vazio se a pergunta for de outro assunto. */
    fun find(question: String): List<Guide> {
        val words = kb.search(question)
        val e = encoder?.embed(question) ?: return words.map { it.guide }
        val p = IntentHead.default.probabilities(e)
        val best = words.firstOrNull()?.score ?: 1.0
        val score = kb.guides.associateWith { g -> p.getValue(g.id) + WORD_WEIGHT * (words.find { it.guide == g }?.score ?: 0.0) / best }
        val ranked = kb.guides.sortedByDescending(score::getValue)
        // Uma palavra em comum não basta para responder quando a rede tem certeza de que é outro assunto.
        val outside = p.getValue(IntentHead.OUTSIDE)
        if (outside >= score.getValue(ranked.first()) || outside > kb.guides.maxOf { p.getValue(it.id) }) return emptyList()
        return ranked.take(3).filterIndexed { i, g -> i == 0 || score.getValue(g) >= score.getValue(ranked.first()) * 0.3 }
    }

    private fun aboutMessage(q: String, v: Verdict): Draft {
        val guide = v.reasons.firstNotNullOfOrNull { ReportBuilder.GUIDE[it.code] }?.let { kb[it] }
        val header = when (v.level) {
            RiskLevel.DANGEROUS -> "Provável golpe. Não clique, não pague e não responda."
            RiskLevel.SUSPICIOUS -> "Desconfie. Confirme por outro meio antes de fazer qualquer coisa."
            RiskLevel.SAFE -> "Não encontrei sinais de golpe, mas isso não garante que seja verdadeira. Confirme antes de pagar ou informar dados."
        }
        val why = v.reasons.joinToString("\n") { "• ${it.message}" }
        val text = listOfNotNull(why.ifEmpty { null }, guide?.body).joinToString("\n\n")
        return Draft("$header\n\n$text".trim(), listOfNotNull("Análise do Sentinela", guide?.title), level = v.level)
    }

    private fun smallTalk(folded: String): String? {
        val t = folded.replace(Regex("[^a-z ]"), " ").replace(Regex(" +"), " ").trim()
        return when {
            GREETING.matches(t) -> "Oi! Tudo certo por aqui. Me conta: aconteceu alguma coisa estranha, ou quer checar uma mensagem?"
            THANKS.matches(t) -> "De nada! Se aparecer algo suspeito, cola aqui antes de clicar ou pagar."
            BYE.matches(t) -> "Até mais! Na dúvida, me chama antes de clicar ou pagar."
            else -> null
        }
    }

    private fun aboutApps(d: DeviceFacts, symptoms: List<String> = emptyList()): Draft {
        val check = if (d.riskyApps.isEmpty()) "Acabei de checar: nenhum app que consigo ver tem perfil de risco.\nNão sou um antivírus completo, e um app malicioso pode se esconder. Se o celular estiver estranho, veja também o Play Protect, na Play Store."
        else "Acabei de checar e vale olhar com calma: ${d.riskyApps.joinToString()}.\nNa aba Apps você vê o motivo de cada um e pode desinstalar. Os marcados como perigosos merecem ação já; os outros podem ser legítimos, se você lembra de ter instalado."
        val data = d.uploads?.let { u -> if (u.isEmpty()) "Nenhum app enviou muitos dados fora da tela nos últimos 7 dias." else "Quem mais enviou dados fora da tela em 7 dias: ${u.joinToString()}. Enviar bastante é normal em backup de fotos e mensagens; estranhe se for um app que você não usa." }
            ?: "Para eu ver também quem envia dados fora da tela, autorize na aba Apps."
        val text = (listOf(check) + symptoms.distinct() + data).joinToString("\n")
        val guide = if (symptoms.any { "propaganda" in it }) kb["adware"] else kb["app-perigoso"]
        return Draft(text, listOf("Checagem feita agora"), listOf(guide, kb["espiao"]).distinct(), chat = true, guide = guide, checked = true)
    }

    private fun aboutDevice(d: DeviceFacts, days: Int, now: Instant): Draft {
        val since = now.toEpochMilli() - days * 86_400_000L
        val recent = d.alerts.filter { it.time >= since }
        val text = buildString {
            append("Nos últimos $days dias, o Sentinela registrou ${recent.size} alerta${if (recent.size == 1) "" else "s"}, ${recent.count { it.level == RiskLevel.DANGEROUS }} de provável golpe.")
            recent.maxByOrNull { it.time }?.let { append("\nO mais recente foi em ${it.kind}: ${it.reason}") }
            append("\nGuarda de links ${if (d.linkGuard) "ativa" else "desligada"} e guarda de mensagens ${if (d.messageGuard) "ativa" else "desligada"}.")
            if (d.riskyApps.isNotEmpty()) append("\nApps com perfil de risco: ${d.riskyApps.joinToString()}.")
            append("\nPeça \"relatório\" para ver tudo.")
        }
        return Draft(text, listOf("Histórico do aparelho"))
    }

    companion object {
        private const val WORD_WEIGHT = 0.25

        private val REPORT = Regex("relatorio|balanco|resumo (da|do|desta|deste|dos|semanal|mensal|de seguranca)")
        private val STATUS = Regex("(voce|sentinela) (ja )?(pegou|achou|encontrou|bloqueou|detectou|barrou)|(eu )?(estou|to|tou) protegid|quantos? (golpes?|alertas?|links?|mensagens)|(meu|o) (celular|aparelho) esta (seguro|protegido)|ultimos? (alertas?|golpes?)|historico|estou protegid|algum app perigoso")
        private val INFECTED = Regex("(quem|algum app|qual app|que app|aplicativo).{0,25}(gasta|gastando|usa|usando|consome|consumindo|manda|mandando|envia|enviando).{0,20}(internet|dados)|alguem.{0,25}(espionando|vigiando|rastreando).{0,25}(celular|telefone|aparelho)|(algo|alguma coisa) (estranh|suspeit)\\w+ (instalad|no (meu )?(celular|telefone|aparelho))|(tem|tenho|ha|existe|esta com|to com|pegou|peguei).{0,25}(virus|malware|(app|aplicativo|programa)s? (perigoso|malicioso|suspeito|espiao)s?|infectad|hacker|hackead)|celular.{0,15}infectad|hackea(do|ram|ndo).{0,15}(meu )?(celular|telefone|aparelho)|(celular|telefone|aparelho).{0,25}hackead|(app|aplicativo|programa).{0,30}(espia|espion|escondid|invisivel|oculto|enviando|mandando)")
        private val OWN_DEVICE = Regex("(meu|no|o|esse|este|do) (celular|telefone|aparelho|android|smartphone)|minha (tela|bateria)")
        private val TELLING = Regex("\\b(acho que|sinto que|to com medo|estou com medo|me ajud|cai (n|em)|mandei|paguei|cliquei|recebi|me ligaram|me mandaram|me ofereceram|minha (mae|avo|filha|esposa|irma) (recebeu|caiu|clicou|passou)|meu (pai|avo|filho|marido|irmao) (recebeu|caiu|clicou|passou))")
        private val SYMPTOMS = listOf(
            Regex("(anuncio|propaganda|pop ?up).{0,40}(nada|sozinh|toda hora|o tempo todo|tela|aparec|abr)|(abre|abrindo|aparece|aparecendo|surge).{0,20}(anuncio|propaganda|pop ?up)") to "Anúncio que abre sozinho costuma vir de um app de propaganda abusiva. Quando aparecer, abra os apps recentes para ver qual app o mostrou.",
            Regex("(se )?(apaga|desliga|reinicia|desligando|reiniciando|apagando)(ndo)?( sozinh| do nada)?") to "Desligar ou reiniciar sozinho é mais comum por bateria gasta, calor ou falta de espaço do que por vírus.",
            Regex("lent[oa]|travando|trava ") to "Lentidão costuma ser falta de espaço ou memória, mas um app abusivo também causa isso.",
            Regex("esquent|quente|fervendo|bateria (acaba|descarrega|some|dura pouco)") to "Esquentar ou gastar bateria parado pode ser app em segundo plano. Veja em Configurações, Bateria, qual consome mais.",
            Regex("(app|aplicativo)s? (que )?(eu )?(nao|n) (instalei|conheco|baixei)|instal\\w+ sozinh|aparec\\w+ (app|aplicativo)") to "App que você não instalou merece atenção: confira a lista na aba Apps.",
        )
        private val GREETING = Regex("(oi+|ola|opa|eai|e ai|hey|bom dia|boa tarde|boa noite|tudo bem|tudo bom)( (sentinela|amigo|tudo (bem|bom|certo)|beleza|blz|como vai|como voce esta))*")
        private val THANKS = Regex("(muito )?(obrigad[oa]|valeu|vlw|brigad[oa])( (mesmo|demais|pela ajuda|sentinela|viu))*")
        private val BYE = Regex("tchau|ate (mais|logo|amanha)|falou|flw")
        private val ASKING = Regex("\\?\\s*$|^(como|o que|oque|qual|quando|quem|por ?que|posso|devo|sera|cai|fiz|cliquei|passei|perdi|roubaram|me ajuda|recebi)")

        private fun days(f: String) = when { Regex("hoje").containsMatchIn(f) -> 1; Regex("mes|mensal|30 dias").containsMatchIn(f) -> 30; Regex("ano|anual").containsMatchIn(f) -> 365; else -> 7 }
    }
}
