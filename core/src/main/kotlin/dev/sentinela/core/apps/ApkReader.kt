package dev.sentinela.core.apps

import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

/** O que interessa de um APK. [tokens] são os sinais do modelo, com os nomes da base de treino. */
class ApkFacts(val permissions: Set<String>, val tokens: Set<String>, val hints: Set<Hint>)

/** Sinais diretos achados no código. */
enum class Hint { MINER, ADS, LOADER }

/** Lê o manifesto e a tabela de textos do código. Só lê o arquivo: nada do app é executado. Espelha ml/src/apkfeat.py. */
class ApkReader(private val hosts: Set<String>) {
    fun read(apk: File): ApkFacts = ZipFile(apk).use { zip ->
        val manifest = zip.getEntry("AndroidManifest.xml")?.let { elements(zip.getInputStream(it).use { s -> s.readBytes() }) }.orEmpty()
        val tokens = HashSet<String>(); val hints = HashSet<Hint>()
        for (e in zip.entries()) {
            if (MINER_FILE.containsMatchIn(e.name)) hints += Hint.MINER
            if (e.name.startsWith("classes") && e.name.endsWith(".dex") && e.size in 1..MAX_DEX) scan(ByteArray(e.size.toInt()).also { DataInputStream(zip.getInputStream(e)).use { s -> s.readFully(it) } }, tokens, hints)
        }
        val permissions = HashSet<String>()
        for ((tag, a) in manifest) {
            val name = a["name"].orEmpty()
            if (tag.startsWith("uses-permission")) { permissions += name; tokens += "RequestedPermissionList_$name" } else KINDS[tag]?.let { tokens += it + name }
            if (tag == "service" || tag == "receiver") a["permission"]?.let { permissions += it }
        }
        ApkFacts(permissions, tokens, hints)
    }

    private fun scan(dex: ByteArray, out: MutableSet<String>, hints: MutableSet<Hint>) {
        if (dex.size < 112 || dex[0] != 'd'.code.toByte()) return
        val b = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN); val n = b.getInt(56); val table = b.getInt(60)
        if (n < 0 || table < 0 || table + 4L * n > dex.size) return
        for (i in 0 until n) {
            var p = b.getInt(table + 4 * i); if (p < 0 || p >= dex.size) continue
            while (p < dex.size && dex[p] < 0) p++
            p++
            var end = p; val limit = minOf(p + MAX_TEXT, dex.size); var useful = false
            // Só vira texto o que pode interessar: são centenas de milhares por app, e o celular sofre para criar todos.
            while (end < limit && dex[end] != 0.toByte()) { if (!useful) STARTS[dex[end].toInt() and 0xFF]?.let { l -> useful = l.any { it.at(dex, end) } }; end++ }
            if (!useful || end >= limit || end == p) continue
            val s = String(dex, p, end - p, Charsets.ISO_8859_1)
            if (s[0] == 'L' && s.last() == ';') {
                if (s == "Ldalvik/system/DexClassLoader;") hints += Hint.LOADER
                if (ADS.any(s::startsWith)) hints += Hint.ADS
            } else {
                if ("://" in s) for (m in URL.findAll(s)) m.groupValues[1].lowercase().let { if (it in hosts) out += "URLDomainList_$it" }
                if (MINER.any { it in s }) hints += Hint.MINER
            }
        }
    }

    private fun ByteArray.at(dex: ByteArray, p: Int): Boolean { if (p + size > dex.size) return false; for (i in indices) if (dex[p + i] != this[i]) return false; return true }

    /** Elementos do manifesto binário: nome e atributos de texto. */
    private fun elements(raw: ByteArray): List<Pair<String, Map<String, String>>> {
        val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN); val pool = ArrayList<String>(); val out = ArrayList<Pair<String, Map<String, String>>>()
        fun u8(p: Int) = raw[p].toInt() and 0xFF
        fun u16(p: Int) = b.getShort(p).toInt() and 0xFFFF
        var pos = 8
        while (pos + 8 <= raw.size) {
            val type = u16(pos); val head = u16(pos + 2); val size = b.getInt(pos + 4)
            if (size < 8) break
            if (type == 1) {
                val utf8 = b.getInt(pos + 16) and 256 != 0; val start = pos + b.getInt(pos + 20)
                for (i in 0 until b.getInt(pos + 8)) {
                    var p = start + b.getInt(pos + head + 4 * i)
                    if (utf8) {
                        p += if (u8(p) and 0x80 != 0) 2 else 1
                        var l = u8(p++); if (l and 0x80 != 0) l = (l and 0x7F shl 8) or u8(p++)
                        pool += String(raw, p, l, Charsets.UTF_8)
                    } else {
                        var l = u16(p); p += 2
                        if (l and 0x8000 != 0) { l = (l and 0x7FFF shl 16) or u16(p); p += 2 }
                        pool += String(raw, p, 2 * l, Charsets.UTF_16LE)
                    }
                }
            } else if (type == 0x102) {
                val body = pos + head; val first = body + u16(body + 8); val step = u16(body + 10)
                val at = HashMap<String, String>()
                for (i in 0 until u16(body + 12)) { val p = first + i * step; if (u8(p + 15) == 3) at[pool[b.getInt(p + 4)]] = pool[b.getInt(p + 16)] }
                out += pool[b.getInt(body + 4)] to at
            }
            pos += size
        }
        return out
    }

    private companion object {
        val URL = Regex("https?://([A-Za-z0-9.-]+)")
        val KINDS = mapOf("activity" to "ActivityList_", "service" to "ServiceList_", "receiver" to "BroadcastReceiverList_", "action" to "IntentFilterList_", "category" to "IntentFilterList_", "uses-feature" to "HardwareComponentsList_")
        const val MAX_DEX = 40_000_000L; const val MAX_TEXT = 160
        val ADS = listOf("Lcom/google/android/gms/ads/", "Lcom/facebook/ads/", "Lcom/applovin/", "Lcom/unity3d/ads/", "Lcom/startapp/", "Lcom/inmobi/", "Lcom/ironsource/", "Lcom/vungle/", "Lcom/mopub/")
        val MINER = listOf("stratum+tcp", "stratum+ssl", "xmrig", "cryptonight", "randomx", "coinhive", "minexmr", "supportxmr", "nanopool")
        /** Trechos que [scan] procura, pela primeira letra. */
        val STARTS = arrayOfNulls<List<ByteArray>>(256).also { a -> (listOf("://", "Ldalvik/system/DexClassLoader;") + ADS + MINER).map { it.toByteArray() }.groupBy { it[0].toInt() }.forEach { (c, l) -> a[c] = l } }
        val MINER_FILE = Regex("(?i)(xmrig|cpuminer|minerd|randomx|cryptonight)")
    }
}
