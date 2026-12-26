package dev.sentinela.core

sealed interface QrContent {
    data class Link(val result: UrlAnalyzer.Result) : QrContent
    data class Pix(val name: String, val city: String, val amount: String?, val key: String?, val url: String?, val crcValid: Boolean) : QrContent
    data class Wifi(val ssid: String, val open: Boolean) : QrContent
    data class Text(val text: String) : QrContent
}

class QrAnalyzer(private val urls: UrlAnalyzer = UrlAnalyzer(), private val messages: MessageAnalyzer = MessageAnalyzer()) {

    data class Result(val content: QrContent, val verdict: Verdict)

    fun analyze(raw: String): Result {
        val text = raw.trim()
        parsePix(text)?.let { return Result(it, pixVerdict(it)) }
        if (text.startsWith("WIFI:", true)) {
            val fields = Regex("(?:^|;)([A-Z]+):((?:\\\\.|[^;\\\\])*)").findAll(text.substring(5)).associate { it.groupValues[1].uppercase() to it.groupValues[2].replace(Regex("\\\\(.)"), "$1") }
            val open = fields["T"].isNullOrEmpty() || fields["T"].equals("nopass", true)
            val reasons = if (open) listOf(Reason("OPEN_WIFI", 0.4, "Rede sem senha: quem estiver por perto pode espionar o tráfego.")) else emptyList()
            return Result(QrContent.Wifi(fields["S"].orEmpty(), open), Verdict.of(reasons))
        }
        if (LINKISH.matches(text)) return urls.analyze(text).let { Result(QrContent.Link(it), it.verdict) }
        return Result(QrContent.Text(text), messages.analyze(text).verdict)
    }

    private fun pixVerdict(p: QrContent.Pix): Verdict {
        val r = mutableListOf<Reason>()
        if (!p.crcValid) r += Reason("PIX_CRC", 0.72, "O código Pix está corrompido ou foi alterado. Não pague.")
        if (p.name.isBlank()) r += Reason("PIX_NO_NAME", 0.4, "O código Pix não diz quem recebe.")
        return Verdict.of(r)
    }

    /** BR Code: padrão EMV em tag-tamanho-valor, com CRC16 no fim. */
    private fun parsePix(text: String): QrContent.Pix? {
        if (!text.startsWith("000201")) return null
        val root = tlv(text) ?: return null
        val account = (26..51).firstNotNullOfOrNull { i -> root["$i"]?.let(::tlv)?.takeIf { it["00"].equals("br.gov.bcb.pix", true) } } ?: return null
        val crcAt = text.length - 4
        val valid = crcAt > 4 && text.regionMatches(crcAt - 4, "6304", 0, 4) && text.substring(crcAt).equals("%04X".format(crc16(text.substring(0, crcAt))), true)
        return QrContent.Pix(root["59"].orEmpty().trim(), root["60"].orEmpty().trim(), root["54"], account["01"], account["25"], valid)
    }

    private fun tlv(s: String): Map<String, String>? {
        val out = LinkedHashMap<String, String>()
        var i = 0
        while (i < s.length) {
            if (i + 4 > s.length) return null
            val len = s.substring(i + 2, i + 4).toIntOrNull() ?: return null
            if (len < 0 || i + 4 + len > s.length) return null
            out[s.substring(i, i + 2)] = s.substring(i + 4, i + 4 + len)
            i += 4 + len
        }
        return out
    }

    companion object {
        private val LINKISH = Regex("(?i)[a-z][a-z0-9+.-]*:\\S+|(?:[\\p{L}\\p{N}-]+\\.)+\\p{L}{2,}(?:[/:?#]\\S*)?")

        /** CRC-16/CCITT-FALSE, exigido pelo manual do BR Code. */
        fun crc16(s: String): Int {
            var crc = 0xFFFF
            for (b in s.toByteArray()) {
                crc = crc xor ((b.toInt() and 0xFF) shl 8)
                repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
                crc = crc and 0xFFFF
            }
            return crc
        }
    }
}
