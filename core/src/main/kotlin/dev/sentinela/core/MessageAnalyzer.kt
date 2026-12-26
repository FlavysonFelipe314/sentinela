package dev.sentinela.core

/**
 * Procura táticas de golpe (o "como") e soma a opinião da rede neural, quando disponível.
 * Muito confiante, a rede levanta no máximo "Desconfie" sozinha. O modelo pequeno, usado na falta dela, nunca alerta sozinho.
 */
class MessageAnalyzer(private val k: Knowledge = Knowledge.shared, private val urls: UrlAnalyzer = UrlAnalyzer(k), private val neural: NeuralScorer? = null) {

    data class Result(val verdict: Verdict, val links: List<UrlAnalyzer.Result>)

    private class Tactic(val code: String, val weight: Double, val message: String, pattern: String) {
        val regex = Regex(pattern)
    }

    fun analyze(text: String): Result {
        val sample = text.take(MAX_CHARS)
        val links = LINK.findAll(sample).map { it.value.trimEnd('.', ',', ')', '!', '?', ';', ':') }.distinct().take(10).map(urls::analyze).toList()
        val t = HashedFeatures.fold(sample).replace(Regex("\\s+"), " ")
        val r = TACTICS.filter { it.regex.containsMatchIn(t) }.map { Reason(it.code, it.weight, it.message) }.toMutableList()

        // Avisos legítimos ("não compartilhe este código") citam senha e código justamente para proteger.
        if (PROTECTIVE.containsMatchIn(t)) r.removeAll { it.code == "CREDENTIAL" }

        if (SAME_NUMBER.containsMatchIn(t)) r.removeAll { it.code == "NEW_NUMBER" }

        links.filter { it.verdict.level != RiskLevel.SAFE }.maxByOrNull { it.verdict.score }?.let {
            r += Reason("BAD_LINK", it.verdict.score.coerceAtMost(0.9), "Contém link suspeito (${it.host}): ${it.verdict.reasons.first().message}")
        }
        val deep = neural?.score(sample)
        if (deep != null) {
            val head = NeuralHead.default
            if (deep >= head.blockAt) r += Reason("ML_HIGH", 0.4, "A rede neural achou o texto muito parecido com mensagens de golpe (${(deep * 100).toInt()}%).")
            else if (deep >= head.warnAt) r += Reason("ML_WARN", 0.2, "A rede neural achou o texto parecido com mensagens de golpe (${(deep * 100).toInt()}%).")
        } else {
            val p = k.messageModel.probability(HashedFeatures.text(sample, k.messageModel.buckets))
            if (p >= k.messageModel.blockAt) r += Reason("ML_HIGH", 0.3, "A IA achou o texto parecido com mensagens de golpe.")
            else if (p >= k.messageModel.warnAt) r += Reason("ML_WARN", 0.15, "A IA achou o texto um pouco parecido com mensagens de golpe.")
        }
        return Result(Verdict.of(r), links)
    }

    companion object {
        private const val MAX_CHARS = 5_000
        private val LINK = Regex("(?i)\\b(?:https?://|www\\.)[^\\s<>\"]+|\\b[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.(?:com|net|org|br|me|ly|app|top|xyz|site|online|shop|info|link|club|vip|live|store|icu|click)\\b(?:/[^\\s<>\"]*)?")
        private val PROTECTIVE = Regex("(nao|nunca) (o |a |os |as )?(compartilh|informe|repass|passe|envie|divulg|forneca)|(nao|nunca) (pedimos|solicitamos|ligamos)")

        private val SAME_NUMBER = Regex("mesmo numero|numero (continua|segue|e o mesmo)")

        private val TACTICS = listOf(
            Tactic("NEW_NUMBER", 0.5, "Alguém diz ter trocado de número: é o início clássico do golpe do falso parente.",
                "(meu|esse e o|esse e meu|este e meu) (numero novo|novo numero)|troquei (de|o) (numero|chip|celular)|(salva|anota) (ai )?(meu|esse|este) (novo )?(numero|contato)|(usando|estou com|to com) (esse|este|outro) numero|celular (quebrou|caiu|estragou|molhou)|perdi (meu |o )?(chip|celular|numero)|(contato|numero) (provisorio|temporario)"),
            Tactic("MONEY_REQUEST", 0.35, "Pede dinheiro, Pix ou pagamento.",
                "(faz|faca|fazer|manda|mande|mandar|envia|envie|transfere|transfira|deposite|preciso de) (um |uma |o |esse |r\\$ ?[\\d.,]+ (no |por )?)?(pix|dinheiro|deposito|transferencia|r\\$)|(me )?empresta|(pagar|quitar) (um|uma|esse|essa) (\\w+ )?(boleto|conta|continha)|\\bpix de teste|(faca|faz|fazer) (a |uma )?transferencia|cobrando.{0,20}(mil|reais|r\\$)"),
            Tactic("SECRECY", 0.4, "Pede segredo: golpistas isolam a vítima de quem poderia alertá-la.",
                "nao (conta|fala|comenta|conte|fale|comente) (nada )?(pra|para|com|isso) ?(ninguem|a familia|o pai|a mae)?|em segredo|fica entre nos"),
            Tactic("CREDENTIAL", 0.5, "Pede senha, código ou dados pessoais. Nenhuma empresa séria pede isso por mensagem.",
                "(informe|informar|confirme|confirma|confirmar|envie|enviar|encaminhe|encaminha|responda|digite|diga|me passa|me passe|me manda|mande|atualize|repasse|consulte com).{0,45}(senha|codigo|token|cpf|cvv|dados|documentos|numeros do cartao|digitos)"),
            Tactic("THREAT", 0.3, "Ameaça com bloqueio, multa ou processo para você agir por medo.",
                "(sera|foi|esta|ser) (\\w+ )?(bloquead|suspens|cancelad|desativad|cassad|negativad|devolvid|clonad|retid)|protesto|intimacao|mandado|prisao|processo em seu nome|pendencia"),
            Tactic("URGENCY", 0.2, "Cria pressa para você não pensar.",
                "imediatamente|urgente|urgencia|ultimo aviso|ultima chance|(somente|so|ainda) hoje|em ate \\d+ ?(h|min|hora)|(em|nas proximas|nos proximos) \\d+ ?(horas|minutos|h\\b|min)|agora mesmo|expira"),
            Tactic("PRIZE", 0.45, "Promete prêmio ou dinheiro inesperado.",
                "(voce|numero|cpf) (foi|e|ganhou).{0,25}(sortead|selecionad|contemplad|ganhador|premi)|ganhou (um|uma|o|a) |valores? a receber|resgate (agora|ja|seu)"),
            Tactic("ADVANCE_FEE", 0.5, "Cobra uma taxa antes de liberar dinheiro, prêmio ou encomenda.",
                "(taxa|tarifa|custas|frete|imposto).{0,40}(libera|receber|sacar|entrega|cadastro)|(libera|receber|sacar|entrega|encomenda|pacote).{0,60}(taxa|tarifa|custas|taxad)|faltou pagar|presente.{0,40}(aeroporto|alfandega|retido|preso)"),
            Tactic("EASY_MONEY", 0.55, "Promete lucro garantido ou retorno rápido demais.",
                "lucro garantido|retorno garantido|(receba|tire|ganhe|vira) (o )?(dobro|triplo|\\d+x|\\d{3,}).{0,25}(hoje|hora|minuto|dia)|% ao dia|\\d+ ?% de lucro|renda extra garantida|dobr\\w+ (o |seu |sua )?(capital|dinheiro|investimento)"),
            Tactic("FAKE_JOB", 0.45, "Oferta de emprego fácil demais, com pagamento diário.",
                "(ganhe|paga|renda|receba|salario|reais).{0,30}(por dia|diari|ao dia)|(curtir|curtindo|avaliar|avaliando) (videos|hoteis|produtos|lojas|filmes)|(chame|chama|add).{0,20}telegram"),
            Tactic("REMOTE_ACCESS", 0.72, "Pede para instalar app de acesso remoto ou ativar acessibilidade: isso entrega o controle do celular.",
                "anydesk|teamviewer|rustdesk|quicksupport|acesso remoto|fontes desconhecidas|(habilit|ativ|permit)\\w* (a |o )?(servico de )?acessibilidade"),
            Tactic("BANK_IMPERSONATION", 0.35, "Fala como central de segurança ou setor de fraudes do banco.",
                "(central|setor|departamento) (de|anti) ?(seguranca|fraude|antifraude)|pix de teste|(cancelar|estornar) (a |o )?(transacao|compra|pix)|(se|caso) (voce )?(nao|n) (reconhec\\w*|foi voce|tenha sido).{0,50}(ligue|ligacao|retorne|fale|contato|0800)"),
            Tactic("EMERGENCY", 0.5, "Usa uma emergência com alguém próximo para arrancar dinheiro. Ligue para a pessoa antes.",
                "(acidente|assaltad|hospital|sequestr|delegacia|emergencia).{0,80}(deposito|pix|transfer|dinheiro|pagamento|r\\$)"),
            Tactic("CARD_PICKUP", 0.75, "Diz que alguém vai buscar seu cartão. Banco nunca recolhe cartão em casa.",
                "motoboy.{0,50}(retirar|buscar|recolher|cartao)|(retirar|buscar|recolher) (o |seu )?cartao"),
            Tactic("SEXTORTION", 0.75, "Chantagem com fotos ou vídeos. Não pague e procure a polícia.",
                "(fotos|video|videos|gravei|imagens).{0,60}(intim|camera|seus contatos|vejam|vazar|divulg).{0,60}(pague|pagar|transfira|btc|bitcoin|pix|contatos)"),
        )
    }
}
