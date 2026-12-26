package dev.sentinela.core

import java.nio.ByteBuffer
import java.security.MessageDigest

/** Modelos e listas embarcados no aplicativo. Tudo é lido do próprio pacote, nunca da rede. */
class Knowledge private constructor() {
    data class Brand(val name: String, val official: List<String>)

    val urlModel = LinearModel.load(open("url_model.bin"))
    val messageModel = LinearModel.load(open("message_model.bin"))
    private val suffixes = words("public_suffixes.txt")
    private val shared = words("shared_hosts.txt")
    private val shorteners = words("shorteners.txt")
    val brands: List<Brand> = lines("brands.txt").map { l ->
        val (name, domains) = l.split('|', limit = 2)
        Brand(name, domains.trim().split(' '))
    }
    private val reputation: LongArray = open("reputation.bin").use { it.readBytes() }.let { b ->
        val buf = ByteBuffer.wrap(b)
        LongArray(b.size / 8) { buf.getLong() }.also { it.sort() }
    }

    val spies by lazy { SpyList(lines("spies.txt").asSequence()) }

    /** Sites recentes, baixados pela proteção online opcional. Somam-se à lista embarcada. */
    @Volatile var recentPhishing: PhishingList? = null

    private val phishing = PhishingList.load(open("phishing.bin").use { it.readBytes() })

    /** Site popular nunca é barrado pela lista: um erro nela não pode bloquear o banco de ninguém. */
    fun isKnownPhishing(host: String): Boolean {
        if (isPopular(host)) return false
        val base = registrable(host); var h = host
        while (true) {
            if (h !in shared && (h in phishing || recentPhishing?.contains(h) == true)) return true
            if (h == base) return false
            h = h.substringAfter('.')
        }
    }

    fun registrable(host: String): String {
        val p = host.split('.')
        if (p.size <= 2) return host
        return p.takeLast(if (p.takeLast(2).joinToString(".") in suffixes) 3 else 2).joinToString(".")
    }

    fun isShared(host: String) = matches(host, shared)
    fun isShortener(host: String) = matches(host, shorteners)

    fun isPopular(host: String): Boolean {
        if (isShared(host)) return false
        val h = MessageDigest.getInstance("SHA-256").digest(registrable(host).toByteArray())
        return reputation.binarySearch(ByteBuffer.wrap(h).getLong()) >= 0
    }

    private fun matches(host: String, set: Set<String>): Boolean {
        var h = host
        while (true) {
            if (h in set) return true
            val dot = h.indexOf('.')
            if (dot < 0) return false
            h = h.substring(dot + 1)
        }
    }

    companion object {
        val shared: Knowledge by lazy { Knowledge() }
        private fun open(name: String) = checkNotNull(Knowledge::class.java.getResourceAsStream("/sentinela/$name")) { "Recurso ausente: $name" }
        private fun lines(name: String) = open(name).bufferedReader().useLines { s -> s.filter { it.isNotBlank() && !it.startsWith("#") }.toList() }
        private fun words(name: String) = lines(name).flatMap { it.trim().split(' ') }.toSet()
    }
}
