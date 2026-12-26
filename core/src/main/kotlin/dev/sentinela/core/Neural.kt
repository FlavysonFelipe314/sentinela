package dev.sentinela.core

import java.io.DataInputStream
import java.io.InputStream
import java.text.Normalizer
import kotlin.math.exp

/** Probabilidade de golpe segundo a rede neural, ou null se ela não estiver disponível. */
fun interface NeuralScorer { fun score(text: String): Double? }

/** Classificador linear sobre o embedding de frase. */
class NeuralHead private constructor(private val bias: Float, val warnAt: Float, val blockAt: Float, private val w: FloatArray) {
    fun probability(embedding: FloatArray): Double {
        require(embedding.size == w.size) { "Embedding com tamanho errado" }
        var z = bias.toDouble()
        for (i in w.indices) z += w[i] * embedding[i]
        return 1 / (1 + exp(-z))
    }

    companion object {
        val default: NeuralHead by lazy { load(checkNotNull(NeuralHead::class.java.getResourceAsStream("/sentinela/neural_head.bin"))) }
        fun load(s: InputStream) = DataInputStream(s.buffered()).use { d ->
            require(String(ByteArray(4).also(d::readFully)) == "SNNH" && d.readInt() == 1) { "Classificador neural inválido" }
            val n = d.readInt()
            NeuralHead(d.readFloat(), d.readFloat(), d.readFloat(), FloatArray(n) { d.readFloat() })
        }
    }
}

/** Tokenizador Unigram (SentencePiece): escolhe a segmentação de maior probabilidade com Viterbi. */
class UnigramTokenizer(stream: InputStream) {
    private val ids = HashMap<String, Int>()
    private val scores: FloatArray
    private val maxLen: Int
    private val unkScore: Double

    init {
        var longest = 1
        scores = DataInputStream(stream.buffered(1 shl 16)).use { d ->
            FloatArray(d.readInt()) { i ->
                val piece = String(ByteArray(d.readUnsignedByte()).also(d::readFully), Charsets.UTF_8)
                if (i >= FIRST_PIECE) { ids[piece] = i; longest = maxOf(longest, piece.length) }
                d.readFloat()
            }
        }
        maxLen = longest
        unkScore = scores.drop(FIRST_PIECE).min() - 10.0
    }

    /** Inclui os marcadores de início e fim e limita o tamanho. */
    fun encode(text: String, maxTokens: Int = Int.MAX_VALUE): IntArray {
        val out = ArrayList<Int>().apply { add(BOS) }
        val s = normalize(text)
        if (s.isNotEmpty()) segment(s, out)
        if (out.size + 1 > maxTokens) while (out.size + 1 > maxTokens) out.removeAt(out.size - 1)
        out += EOS
        return out.toIntArray()
    }

    private fun segment(s: String, out: MutableList<Int>) {
        val best = DoubleArray(s.length + 1) { Double.NEGATIVE_INFINITY }.also { it[0] = 0.0 }
        val from = IntArray(s.length + 1); val id = IntArray(s.length + 1)
        var i = 0
        while (i < s.length) {
            val step = Character.charCount(s.codePointAt(i))
            var single = false
            for (e in i + step..minOf(s.length, i + maxLen)) {
                val t = ids[s.substring(i, e)] ?: continue
                if (e == i + step) single = true
                val v = best[i] + scores[t]
                if (v > best[e]) { best[e] = v; from[e] = i; id[e] = t }
            }
            if (!single && best[i] + unkScore > best[i + step]) { best[i + step] = best[i] + unkScore; from[i + step] = i; id[i + step] = UNK }
            i += step
        }
        val rev = ArrayList<Int>()
        var e = s.length
        while (e > 0) { if (!(id[e] == UNK && rev.lastOrNull() == UNK)) rev += id[e]; e = from[e] }
        out += rev.asReversed()
    }

    private fun normalize(text: String): String {
        val n = Normalizer.normalize(text, Normalizer.Form.NFKC).map { if (it.isWhitespace() || it == '\u200B') ' ' else it }.filterNot { it.isISOControl() || it == '\uFE0F' }.joinToString("")
        val t = n.replace(Regex(" {2,}"), " ").replace(' ', '▁')
        return if (t.isEmpty() || t.startsWith("▁")) t else "▁$t"
    }

    companion object { const val BOS = 0; const val EOS = 2; const val UNK = 3; private const val FIRST_PIECE = 4 }
}

/** Transforma texto em embedding de frase, ou devolve null se o modelo não puder rodar. */
fun interface TextEncoder { fun embed(text: String): FloatArray? }

/** Classifica o assunto de uma pergunta. "fora" significa fora do assunto. */
class IntentHead private constructor(val labels: List<String>, private val bias: FloatArray, private val w: Array<FloatArray>) {
    fun probabilities(e: FloatArray): Map<String, Double> {
        val z = labels.indices.map { i -> var s = bias[i].toDouble(); for (j in e.indices) s += w[i][j] * e[j]; s }
        val top = z.max(); val x = z.map { exp(it - top) }; val sum = x.sum()
        return labels.indices.associate { labels[it] to x[it] / sum }
    }

    companion object {
        const val OUTSIDE = "fora"
        val default: IntentHead by lazy {
            DataInputStream(checkNotNull(IntentHead::class.java.getResourceAsStream("/sentinela/intent_head.bin")).buffered()).use { d ->
                require(String(ByteArray(4).also(d::readFully)) == "SNIH") { "Classificador de assunto inválido" }
                val n = d.readInt(); val dim = d.readInt()
                IntentHead(List(n) { String(ByteArray(d.readUnsignedShort()).also(d::readFully)) }, FloatArray(n) { d.readFloat() }, Array(n) { FloatArray(dim) { d.readFloat() } })
            }
        }
    }
}
