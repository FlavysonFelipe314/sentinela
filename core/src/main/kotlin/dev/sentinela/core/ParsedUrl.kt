package dev.sentinela.core

import java.net.IDN
import java.net.URLDecoder
import java.util.Locale

/** Parser tolerante: precisa enxergar o mesmo destino que o navegador, inclusive em links malformados de propósito. */
internal data class ParsedUrl(
    val scheme: String, val userInfo: String?, val host: String, val unicodeHost: String,
    val port: Int?, val path: String, val query: String,
) {
    val isWeb get() = scheme == "http" || scheme == "https"

    companion object {
        private val SCHEME = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):(.*)$", RegexOption.DOT_MATCHES_ALL)

        fun parse(raw: String): ParsedUrl? {
            // Navegadores descartam tab e quebra de linha dentro da URL; golpistas usam isso para enganar filtros.
            val clean = raw.trim { it <= ' ' }.filterNot { it == '\t' || it == '\n' || it == '\r' }
            if (clean.isEmpty()) return null
            val m = SCHEME.find(clean)
            val hostPort = m != null && m.groupValues[1].contains('.') && m.groupValues[2].firstOrNull()?.isDigit() == true
            val scheme = if (m == null || hostPort) "https" else m.groupValues[1].lowercase(Locale.ROOT)
            if (scheme != "http" && scheme != "https") return ParsedUrl(scheme, null, "", "", null, clean, "")
            val rest = (if (m == null || hostPort) clean else m.groupValues[2]).trimStart('/', '\\')
            val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' || it == '\\' }.let { if (it < 0) rest.length else it }
            val authority = rest.substring(0, end)
            val tail = rest.substring(end)
            val at = authority.lastIndexOf('@')
            var host = authority.substring(at + 1)
            var port: Int? = null
            if (!host.startsWith("[")) Regex(":(\\d*)$").find(host)?.let { port = it.groupValues[1].toIntOrNull(); host = host.substring(0, it.range.first) }
            host = decode(host).replace('。', '.').lowercase(Locale.ROOT).trim('.')
            if (host.isEmpty() || host.any { it.isWhitespace() }) return null
            val ascii = runCatching { IDN.toASCII(host, IDN.ALLOW_UNASSIGNED).lowercase(Locale.ROOT) }.getOrNull() ?: return null
            val unicode = runCatching { IDN.toUnicode(ascii, IDN.ALLOW_UNASSIGNED) }.getOrDefault(host)
            val q = tail.indexOf('?')
            val hash = tail.indexOf('#').let { if (it < 0) tail.length else it }
            val hasQuery = q in 0 until hash
            return ParsedUrl(
                scheme, if (at >= 0) authority.substring(0, at) else null, ascii, unicode, port,
                tail.substring(0, if (hasQuery) q else hash), if (hasQuery) tail.substring(q + 1) else "",
            )
        }

        fun decode(s: String): String = if ('%' !in s) s else runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
    }
}
