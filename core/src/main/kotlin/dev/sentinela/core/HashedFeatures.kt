package dev.sentinela.core

import java.text.Normalizer
import java.util.Locale

/** Espelho de ml/src/common.py. ModelParityTest falha se os dois lados divergirem. */
internal object HashedFeatures {
    private const val OFFSET = -2128831035 // 2166136261 em 32 bits com sinal
    private const val PRIME = 16777619

    fun fnv(bytes: ByteArray, start: Int = 0, end: Int = bytes.size): Int {
        var h = OFFSET
        for (i in start until end) h = (h xor (bytes[i].toInt() and 0xFF)) * PRIME
        return h
    }

    fun host(host: String, buckets: Int): IntArray {
        val b = "^$host$".toByteArray()
        val out = HashSet<Int>()
        for (n in 3..5) for (i in 0..b.size - n) out += Integer.remainderUnsigned(fnv(b, i, i + n), buckets)
        return out.toIntArray()
    }

    fun text(text: String, buckets: Int): IntArray {
        val t = tokens(text)
        val out = HashSet<Int>()
        for (g in t + t.zipWithNext { a, b -> "$a $b" }) out += Integer.remainderUnsigned(fnv(g.toByteArray()), buckets)
        return out.toIntArray()
    }

    private val MARKS = Regex("[\\u0300-\\u036f]")
    private val URL = Regex("(https?://|www\\.)[^ \\n\\t]+|[a-z0-9-]+(\\.[a-z0-9-]+)*\\.(com|net|org|br|me|ly|app|top|xyz|site|online|shop|info|link|club|vip|live)(/[^ \\n\\t]*)?")
    private val MONEY = Regex("(r\\$|\\$|£|€) ?[0-9][0-9.,]*")
    private val PHONE = Regex("[0-9][0-9 ()-]{7,}[0-9]")
    private val NUM = Regex("[0-9]+")
    private val WORD = Regex("[a-z]+")

    fun fold(text: String): String = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(MARKS, "")

    fun tokens(text: String): List<String> {
        val t = fold(text).replace(URL, " xxurl ").replace(MONEY, " xxmoney ").replace(PHONE, " xxphone ").replace(NUM, " xxnum ")
        return WORD.findAll(t).map { it.value }.toList()
    }
}
