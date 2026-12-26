package dev.sentinela.core

class UrlAnalyzer(private val k: Knowledge = Knowledge.shared) {

    data class Result(val url: String, val host: String, val verdict: Verdict)

    fun analyze(raw: String): Result = analyze(raw, depth = 0)

    private fun analyze(raw: String, depth: Int): Result {
        val u = ParsedUrl.parse(raw)
            ?: return Result(raw, "", Verdict.of(listOf(Reason("MALFORMED", 0.5, "O endereço está malformado e não dá para saber aonde ele leva."))))
        if (!u.isWeb) return Result(raw, "", Verdict.of(schemeReasons(u.scheme)))

        val host = u.host.removePrefix("www.")
        val official = k.brands.any { b -> b.official.any { host.isUnder(it) } } && !k.isShared(host)
        val popular = k.isPopular(host)
        val ip = isIp(host)
        val r = mutableListOf<Reason>()

        if (u.userInfo != null) r += Reason("USERINFO", 0.72, "O texto antes do \"@\" é isca: o site verdadeiro é $host.")
        if (ip && !isPrivate(host)) r += Reason("IP_HOST", 0.5, "O link usa um número de IP em vez de um nome de site.")
        if (u.scheme == "http" && !isPrivate(host)) r += Reason("NO_TLS", 0.15, "A conexão não é criptografada (http).")
        if (u.port != null && u.port != 80 && u.port != 443 && !isPrivate(host)) r += Reason("PORT", 0.15, "Usa uma porta incomum (${u.port}).")
        if (mixedScripts(u.unicodeHost)) r += Reason("HOMOGLYPH", 0.72, "O endereço mistura alfabetos para imitar outro site.")
        else if ("xn--" in host) r += Reason("PUNYCODE", 0.2, "O endereço usa caracteres especiais: ${u.unicodeHost}")

        if (!official) {
            if (k.isKnownPhishing(host)) r += Reason("KNOWN_PHISHING", 0.8, "Está em uma lista pública de sites que roubam dados.")
            if (!popular && !ip) impersonated(u.unicodeHost.removePrefix("www."), host)?.let(r::add)
            if (k.isShortener(host)) r += Reason("SHORTENER", 0.36, "Link encurtado: o destino real está escondido.")
            else if (k.isShared(host)) r += Reason("SHARED_HOST", 0.15, "Hospedado em uma plataforma onde qualquer pessoa publica páginas.")
            if (!popular && !ip) {
                val p = k.urlModel.probability(HashedFeatures.host(host, k.urlModel.buckets))
                val pct = (p * 100).toInt()
                if (p >= k.urlModel.blockAt) r += Reason("ML_HIGH", 0.5, "A IA achou o endereço muito parecido com sites de golpe ($pct%).")
                else if (p >= k.urlModel.warnAt) r += Reason("ML_WARN", 0.37, "A IA achou o endereço parecido com sites de golpe ($pct%).")
                if (host.substringAfterLast('.') in RISKY_TLD) r += Reason("RISKY_TLD", 0.2, "A terminação .${host.substringAfterLast('.')} é muito usada em golpes.")
                if (host.removeSuffix(k.registrable(host)).count { it == '.' } >= 3) r += Reason("DEEP_SUBDOMAIN", 0.2, "O endereço tem subdomínios demais.")
                if (BAIT.containsMatchIn(HashedFeatures.fold(host + ParsedUrl.decode(u.path)))) r += Reason("BAIT", 0.2, "O endereço usa palavras típicas de isca, como senha, CPF ou prêmio.")
            }
        }
        val path = ParsedUrl.decode(u.path).lowercase()
        if (EXECUTABLE.any(path::endsWith)) r += Reason("APP_DOWNLOAD", if (official) 0.2 else 0.6, "O link baixa um aplicativo fora da loja oficial.")

        if (depth == 0) nestedUrl(u.query)?.let { target ->
            val nested = analyze(target, 1)
            if (nested.host.isNotEmpty() && k.registrable(nested.host) != k.registrable(host)) {
                r += Reason("REDIRECT", 0.1, "O link redireciona para ${nested.host}.")
                if (nested.verdict.level != RiskLevel.SAFE) r += nested.verdict.reasons.filter { n -> r.none { it.code == n.code } }
            }
        }
        return Result(raw, if (host == u.unicodeHost.removePrefix("www.")) host else "${u.unicodeHost} ($host)", Verdict.of(r))
    }

    private fun schemeReasons(scheme: String) = when (scheme) {
        "javascript", "data", "vbscript", "file", "content", "blob" -> listOf(Reason("DANGEROUS_SCHEME", 0.9, "O link tenta executar código em vez de abrir um site."))
        "intent", "android-app" -> listOf(Reason("INTENT_SCHEME", 0.5, "O link tenta abrir um aplicativo do celular diretamente."))
        "tel", "mailto", "sms", "smsto", "geo", "market", "whatsapp" -> emptyList()
        else -> listOf(Reason("UNKNOWN_SCHEME", 0.36, "O link usa um formato desconhecido ($scheme)."))
    }

    private fun impersonated(unicodeHost: String, asciiHost: String): Reason? {
        for (skeleton in skeletons(unicodeHost)) {
            val tokens = skeleton.split('.', '-', '_').flatMap { t -> listOf(t, t.trim { it.isDigit() }) }.filter { it.isNotEmpty() }.distinct()
            for (b in k.brands) {
                val n = b.name
                val hit = tokens.any { t ->
                    t == n || (n.length >= 8 && n in t) ||
                        (t.startsWith(n) && t.removePrefix(n) in AFFIX) || (t.endsWith(n) && t.removeSuffix(n) in AFFIX)
                }
                if (hit) {
                    val w = if (n in COMMON_WORDS && !k.isShared(asciiHost)) 0.45 else 0.75
                    return Reason("BRAND", w, "Usa o nome \"$n\", mas não é o site oficial (${b.official.first()}).")
                }
                if (n.length >= 6 && tokens.any { it.length >= 6 && oneEdit(it, n) })
                    return Reason("TYPOSQUAT", 0.72, "O nome é quase igual a \"$n\", com uma letra trocada. O oficial é ${b.official.first()}.")
            }
        }
        return null
    }

    /** Desfaz truques visuais: paypa1 -> paypal, аpple (cirílico) -> apple, rnercado -> mercado. */
    private fun skeletons(host: String): Set<String> {
        val latin = HashedFeatures.fold(host).map { CONFUSABLE[it] ?: it }.joinToString("")
        val leet = latin.map { LEET[it] ?: it }.joinToString("")
        return linkedSetOf(latin, leet.replace('1', 'l'), leet.replace('1', 'i'), leet.replace("rn", "m").replace("vv", "w"))
    }

    private fun nestedUrl(query: String): String? = query.split('&').asSequence()
        .map { ParsedUrl.decode(it.substringAfter('=', "")) }
        .firstOrNull { it.startsWith("http://", true) || it.startsWith("https://", true) || it.startsWith("//") }

    private fun String.isUnder(domain: String) = this == domain || endsWith(".$domain")

    private fun isIp(host: String) = host.startsWith("[") || host.matches(IPV4) || host.matches(PACKED_IP)

    private fun isPrivate(host: String): Boolean {
        if (host == "localhost") return true
        if (!host.matches(IPV4)) return false
        val (a, b) = host.split('.').map { it.toInt() }
        return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31)
    }

    private fun mixedScripts(host: String): Boolean = host.split('.').any { label ->
        label.filter { it.isLetter() }.map { Character.UnicodeScript.of(it.code) }.toSet().let { s ->
            Character.UnicodeScript.LATIN in s && (Character.UnicodeScript.CYRILLIC in s || Character.UnicodeScript.GREEK in s)
        }
    }

    companion object {
        private val IPV4 = Regex("\\d{1,3}(\\.\\d{1,3}){3}")
        private val PACKED_IP = Regex("\\d+|0x[0-9a-f]+(\\.[0-9a-fx]+)*")
        private val RISKY_TLD = "top xyz site online shop club icu cfd sbs buzz click vip tk ml ga cf gq rest cyou zip mov lol fun store website space".split(' ').toSet()
        private val EXECUTABLE = listOf(".apk", ".apks", ".xapk", ".exe", ".msi", ".scr", ".bat")
        private val BAIT = Regex("login|senha|verific|verify|atualiz|regulariz|desbloque|recadastr|\\bcpf|premio|resgat|boleto|signin|account|wallet|2via|liberacao")
        private val AFFIX = "br app online seguro segura seguranca cliente clientes banco login id suporte oficial promo pay net web portal card cartao empresas brasil fatura pontos".split(' ').toSet()
        private val COMMON_WORDS = setOf("caixa", "apple", "americanas", "amazon")
        private val LEET = mapOf('0' to 'o', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't')
        private val CONFUSABLE = mapOf(
            'а' to 'a', 'е' to 'e', 'о' to 'o', 'р' to 'p', 'с' to 'c', 'у' to 'y', 'х' to 'x', 'і' to 'i', 'ѕ' to 's', 'к' to 'k', 'м' to 'm', 'т' to 't', 'в' to 'b', 'н' to 'h',
            'α' to 'a', 'ο' to 'o', 'ε' to 'e', 'ι' to 'i', 'κ' to 'k', 'ν' to 'v', 'ρ' to 'p', 'τ' to 't', 'ı' to 'i', 'ł' to 'l', 'ø' to 'o',
        )

        /** Uma troca, inserção, remoção ou transposição de letras vizinhas. */
        internal fun oneEdit(a: String, b: String): Boolean {
            if (a == b || kotlin.math.abs(a.length - b.length) > 1) return false
            var i = 0
            while (i < a.length && i < b.length && a[i] == b[i]) i++
            val ra = a.substring(i); val rb = b.substring(i)
            return ra.drop(1) == rb.drop(1) || ra == rb.drop(1) || ra.drop(1) == rb ||
                (ra.length >= 2 && rb.length >= 2 && ra[0] == rb[1] && ra[1] == rb[0] && ra.drop(2) == rb.drop(2))
        }
    }
}
