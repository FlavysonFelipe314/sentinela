package dev.sentinela.core.assistant

import dev.sentinela.core.HashedFeatures
import kotlin.math.ln

data class Guide(val id: String, val title: String, val keywords: String, val body: String)

/** Busca BM25 sobre os guias embarcados. Título e palavras-chave pesam mais que o corpo. */
class KnowledgeBase(val guides: List<Guide> = bundled) {
    data class Hit(val guide: Guide, val score: Double)

    private val docs = guides.map { g -> HashMap<String, Double>().also { m -> stems(g.title).forEach { m.merge(it, 3.0, Double::plus) }; stems(g.keywords).forEach { m.merge(it, 3.0, Double::plus) }; stems(g.body).forEach { m.merge(it, 1.0, Double::plus) } } }
    private val lengths = docs.map { it.values.sum() }
    private val avg = lengths.average()
    private val df = docs.flatMap { it.keys }.groupingBy { it }.eachCount()

    operator fun get(id: String) = guides.first { it.id == id }

    fun search(query: String, limit: Int = 3): List<Hit> {
        val q = stems(query).toSet()
        fun idf(t: String) = (df[t] ?: 0).let { n -> ln(1 + (guides.size - n + 0.5) / (n + 0.5)) }
        val total = q.sumOf(::idf)
        return guides.indices.filter { i -> q.filter { it in docs[i] }.sumOf(::idf) >= MIN_COVERAGE * total }.map { i ->
            Hit(guides[i], q.sumOf { t ->
                val tf = docs[i][t] ?: return@sumOf 0.0
                idf(t) * tf * 2.2 / (tf + 1.2 * (0.25 + 0.75 * lengths[i] / avg))
            })
        }.filter { it.score >= MIN_SCORE }.sortedByDescending { it.score }.take(limit).let { h -> h.filter { it.score >= h.first().score * 0.45 } }
    }

    companion object {
        /** Abaixo disto o assistente diz que não sabe, em vez de chutar. */
        const val MIN_SCORE = 3.2
        /** Parte da pergunta que o guia precisa cobrir: evita que "receita de bolo" caia em Receita Federal. */
        private const val MIN_COVERAGE = 0.35
        private val STOP = "a o as os um uma de do da dos das e em no na nos nas que se por para pra pro com como eu me meu minha meus minhas seu sua seus voce ele ela isso esse essa este esta foi ser estar tem ter ta to sao mais mas ou ao aos the acho agora fazer faco faz posso devo quero qual quais quando onde porque sobre ja nao sim muito algum alguma alguem coisa oi ola bom dia tarde noite favor ajuda".split(' ').toSet()

        internal fun stems(text: String): List<String> = Regex("[a-z0-9]+").findAll(HashedFeatures.fold(text)).map { it.value }.filter { it.length > 1 && it !in STOP }.map(::stem).toList()

        /** Redução leve: junta plural, gênero e as conjugações mais comuns. */
        private fun stem(w: String): String {
            var s = w
            for (suf in SUFFIXES) if (s.length - suf.length >= 4 && s.endsWith(suf)) { s = s.dropLast(suf.length); break }
            return s
        }
        private val SUFFIXES = listOf("amentos", "amento", "aram", "eram", "iram", "ando", "endo", "indo", "ados", "adas", "idos", "idas", "coes", "cao", "ado", "ada", "ido", "ida", "ar", "er", "ir", "ei", "ou", "eu", "iu", "es", "as", "os", "a", "e", "o", "s")

        val bundled: List<Guide> by lazy {
            checkNotNull(KnowledgeBase::class.java.getResource("/sentinela/guides.txt")).readText().replace("\r", "").split(Regex("(?m)^# ")).filter { it.isNotBlank() }.map { b ->
                val (id, title, keys) = b.lineSequence().first().split(" | ")
                Guide(id, title, keys, b.substringAfter('\n').trim())
            }
        }
    }
}
