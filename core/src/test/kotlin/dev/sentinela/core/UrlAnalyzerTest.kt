package dev.sentinela.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UrlAnalyzerTest {
    private val a = UrlAnalyzer()
    private fun check(expected: RiskLevel, code: String?, url: String) {
        val v = a.analyze(url).verdict
        assertEquals(expected, v.level, "$url -> $v")
        if (code != null) assertTrue(v.reasons.any { it.code == code }, "$url deveria ter $code: $v")
    }

    @Test fun `sites oficiais passam`() = listOf(
        "https://www.itau.com.br/", "https://www.gov.br/receitafederal/pt-br", "https://detran.sp.gov.br", "https://login.microsoftonline.com/common/oauth2",
        "https://www.youtube.com/watch?v=abc", "https://pt.wikipedia.org/wiki/Brasil", "https://www.google.com/search?q=senha+do+wifi", "https://github.com/login",
    ).forEach { check(RiskLevel.SAFE, null, it) }

    @Test fun `imitacao de marca`() = listOf(
        "https://itau-seguranca.com/login", "https://nubankbr.com", "https://correios-taxa.shop/br", "http://bradesco.com.br.cliente-ok.xyz/", "https://caixa.web.app",
    ).forEach { check(RiskLevel.DANGEROUS, "BRAND", it) }

    @Test fun `letra trocada e numeros no lugar de letras`() {
        check(RiskLevel.DANGEROUS, "TYPOSQUAT", "https://bradecso.com")
        check(RiskLevel.DANGEROUS, "TYPOSQUAT", "https://paypa1.com")
        check(RiskLevel.DANGEROUS, "BRAND", "https://rnercadolivre.com")
    }

    @Test fun `homoglifo cirilico em unicode e em punycode`() {
        check(RiskLevel.DANGEROUS, "HOMOGLYPH", "https://pаypal.com") // primeiro "a" é cirílico
        check(RiskLevel.DANGEROUS, "HOMOGLYPH", "https://" + java.net.IDN.toASCII("pаypal.com"))
    }

    @Test fun `truques de parser`() {
        check(RiskLevel.DANGEROUS, "USERINFO", "https://www.itau.com.br@exemplo-ruim.com/")
        check(RiskLevel.DANGEROUS, "DANGEROUS_SCHEME", "java\nscript:alert(1)")
        assertEquals("exemplo-ruim.com", a.analyze("https:\\\\exemplo-ruim.com\\www.itau.com.br").host)
        assertEquals("exemplo-ruim.com", a.analyze("https://exemplo-ruim.com#@www.itau.com.br").host)
        assertEquals("exemplo-ruim.com", a.analyze("https://exemplo%2Druim.com/").host)
        assertEquals("example.com", a.analyze("example.com:8080/x").host)
    }

    @Test fun `ip publico alerta e roteador de casa nao`() {
        check(RiskLevel.SUSPICIOUS, "IP_HOST", "http://45.13.22.9/pix")
        check(RiskLevel.SUSPICIOUS, "IP_HOST", "https://3232235777/")
        check(RiskLevel.SAFE, null, "http://192.168.0.1/")
    }

    @Test fun `encurtador apk e redirecionamento`() {
        check(RiskLevel.SUSPICIOUS, "SHORTENER", "https://bit.ly/3abc")
        assertTrue(a.analyze("https://exemplo.com.br/modulo.apk").verdict.level != RiskLevel.SAFE)
        check(RiskLevel.DANGEROUS, "BRAND", "https://www.google.com/url?q=https%3A%2F%2Fitau-seguranca.com%2Flogin")
    }

    @Test fun `entradas estranhas nunca derrubam o app`() {
        val rnd = java.util.Random(1)
        val alphabet = "ahtps:/\\@.%?#[]&=01xn-- \t\nçа。٣".toCharArray()
        repeat(50_000) {
            val s = String(CharArray(rnd.nextInt(40)) { alphabet[rnd.nextInt(alphabet.size)] })
            a.analyze(s); a.analyze("https://$s")
        }
    }
}
