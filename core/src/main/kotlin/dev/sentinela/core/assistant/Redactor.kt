package dev.sentinela.core.assistant

/** Esconde dados pessoais antes de um texto sair do celular. Não reconhece nomes nem endereços: o app avisa disso. */
object Redactor {
    private val RULES = listOf(
        Regex("\\b000201\\S{20,}(?: \\S+)*?6304[0-9A-Fa-f]{4}\\b") to "[código Pix]",
        Regex("[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+") to "[e-mail]",
        Regex("\\b[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}\\b") to "[chave Pix]",
        // O caminho de um link pode trazer código ou dado da pessoa; o domínio basta para falar dele.
        Regex("(\\b(?:https?://)?(?:[\\w-]+\\.)+[a-zA-Z]{2,})/[^\\s]+") to "$1/…",
        Regex("(?i)\\b((?:c[óo]digo|senha|pin|token|cvv)\\b[^\\d\\n]{0,20})\\d{3,8}\\b") to "$1[código]",
        Regex("\\b\\d{3}\\.\\d{3}\\.\\d{3}-\\d{2}\\b") to "[CPF]",
        Regex("\\b\\d{2}\\.\\d{3}\\.\\d{3}/\\d{4}-\\d{2}\\b") to "[CNPJ]",
        Regex("\\b(?:\\d{4}[ -]){3}\\d{1,7}\\b") to "[cartão]",
        Regex("(?<![\\w,.])(?:\\+?55 ?)?\\(?\\d{2}\\)? ?9? ?\\d{4}[- ]\\d{4}\\b|\\b0[38]00[ -]?\\d{3}[ -]?\\d{3,4}\\b") to "[telefone]",
        Regex("(?<!R\\$ ?)(?<![\\d.,])\\d{6,}(?:[-.]\\d+)*\\b") to "[número]",
    )

    fun mask(text: String): String = RULES.fold(text) { t, (r, by) -> r.replace(t, by) }
}
