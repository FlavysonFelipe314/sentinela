package dev.sentinela.core.assistant

import dev.sentinela.core.HashedFeatures

/**
 * Filtro das respostas do LLM. Barra erros conhecidos e dados inventados, mas não garante a resposta.
 * Roda no celular: nem o servidor nem o modelo decidem o que a pessoa vê.
 */
object ChatGuard {
    /** Verdadeiro se [text] não inventa números ou endereços ausentes de [known] nem dá um conselho sabidamente perigoso. */
    fun accepts(text: String, known: String): Boolean {
        val k = known.lowercase()
        if (NUMBER.findAll(text).any { it.value !in k && it.value !in PUBLIC }) return false
        if (ADDRESS.findAll(text.lowercase()).any { it.value !in k }) return false
        return HashedFeatures.fold(text).split(Regex("[.!?;\\n]+")).none { s -> ALWAYS_BAD.containsMatchIn(s) || (BAD_UNLESS_DENIED.containsMatchIn(s) && !DENIED.containsMatchIn(s)) }
    }

    /** Tira de [text] só as frases que [accepts] recusa. */
    fun keep(text: String, known: String): String = text.replace("**", "").split(Regex("(?<=[.!?]\\s)|(?<=\\n)")).filter { it.isBlank() || accepts(it, known) }.joinToString("").trim()

    /** Trecho já completo, para mostrar a resposta aos poucos sem exibir uma frase antes de conferi-la. */
    fun complete(partial: String): String = partial.take(partial.indexOfLast { it in ".!?\n" } + 1).trimEnd()

    /** Polícia, SAMU, CVV, denúncias e "24 horas" são públicos e corretos sem precisar de fonte. */
    private val PUBLIC = setOf("190", "192", "188", "180", "181", "100", "24")
    private val NUMBER = Regex("\\d{2,}")
    private val ADDRESS = Regex("https?://\\S+|www\\.\\S+|\\b[a-z0-9-]+\\.(?:com|net|org|gov|br|app|io|info)\\b")
    private val ALWAYS_BAD = Regex("(procure|verifique|confira|veja).{0,30}(cadeado|selos? de seguranca)|ajud\\w+ o golpista|nao (avise|procure|ligue|confie)[^,]{0,20}(seu banco|o banco|a policia)|nao (precisa|e necessario) (avisar|procurar|ligar)")
    private val BAD_UNLESS_DENIED = Regex("\\b(e|parece|esta) (verdadeir[oa]|segur[oa]|legitim[oa]|confiavel)\\b|pode (confiar|clicar|pagar|depositar|transferir|enviar|mandar|passar|fazer o pix)|(faca|envie|mande) o pix|(deposite|transfira|pague) |(informe|envie|passe|mande|me diga)[^,]{0,25}(senha|codigo|cvv|token)")
    private val DENIED = Regex("\\b(nao|nunca|jamais|nem|se|antes de|sem|evite|pare)\\b")
}
