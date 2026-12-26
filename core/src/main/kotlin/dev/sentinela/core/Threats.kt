package dev.sentinela.core

import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Sites de phishing conhecidos, guardados como hash de 64 bits. */
class PhishingList private constructor(private val hashes: LongArray) {
    val size get() = hashes.size

    operator fun contains(host: String) = hashes.binarySearch(hash(host)) >= 0

    companion object {
        /** Lista muito menor que o normal indica arquivo cortado; muito maior, arquivo errado. */
        private val PLAUSIBLE = 3_000..3_000_000
        private val HOST = Regex("(?:[a-z0-9_](?:[a-z0-9_-]{0,61}[a-z0-9_])?\\.)+[a-z][a-z0-9-]{1,62}")

        internal fun hash(host: String): Long = ByteBuffer.wrap(MessageDigest.getInstance("SHA-256").digest(host.toByteArray())).getLong()

        fun load(binary: ByteArray): PhishingList {
            val b = ByteBuffer.wrap(binary)
            return PhishingList(LongArray(binary.size / 8) { b.getLong() }.also { it.sort() })
        }

        /** Converte a lista pública em texto. Devolve null se o conteúdo não parecer uma lista de sites. */
        fun parse(text: InputStream): ByteArray? {
            val out = HashSet<Long>(); var lines = 0
            text.bufferedReader().forEachLine { l ->
                if (++lines <= PLAUSIBLE.last) l.trim().lowercase().removePrefix("www.").takeIf { it.length in 4..253 && HOST.matches(it) }?.let { out += hash(it) }
            }
            if (lines > PLAUSIBLE.last || out.size !in PLAUSIBLE || out.size < lines * 0.8) return null
            return ByteBuffer.allocate(out.size * 8).apply { out.forEach(::putLong) }.array()
        }
    }
}

/** App de espionagem conhecido. [stalkerware] falso indica app de controle vendido abertamente, como controle parental. */
data class KnownSpy(val name: String, val stalkerware: Boolean)

/** Reconhece por nome de pacote ou certificado: trocar o nome e o ícone do app não o esconde. */
class SpyList(lines: Sequence<String>) {
    private val byPackage = HashMap<String, KnownSpy>(); private val byCertificate = HashMap<String, KnownSpy>()

    init {
        for (l in lines) {
            val (name, type, packages, certificates) = l.split('|').takeIf { it.size == 4 } ?: continue
            val spy = KnownSpy(name, type == "spy")
            packages.split(',').filter { it.isNotEmpty() }.forEach { byPackage[it] = spy }
            certificates.split(',').filter { it.isNotEmpty() }.forEach { byCertificate[it] = spy }
        }
    }

    fun find(packageName: String, certificates: Collection<String> = emptyList()): KnownSpy? =
        byPackage[packageName] ?: certificates.firstNotNullOfOrNull { byCertificate[it.uppercase()] }
}
