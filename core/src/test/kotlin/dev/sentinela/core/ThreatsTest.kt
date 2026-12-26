package dev.sentinela.core

import kotlin.test.*

class ThreatsTest {
    private val k = Knowledge.shared

    @Test fun `site da lista publica e barrado e subdominio tambem`() {
        assertTrue(k.isKnownPhishing("bv3.impact11.xyz"))
        assertTrue(k.isKnownPhishing("login.pp-verify-help.com"))
        assertEquals(RiskLevel.DANGEROUS, UrlAnalyzer().analyze("https://pp-verify-help.com/").verdict.level)
    }

    @Test fun `erro na lista nao bloqueia site popular nem plataforma inteira`() {
        for (h in listOf("amazon.ie", "mercadolibre.com.ar", "gravatar.com", "pastebin.com", "google.com", "itau.com.br", "outro-negocio.weebly.com")) assertFalse(k.isKnownPhishing(h), h)
    }

    @Test fun `reconhece espiao pelo pacote ou pelo certificado`() {
        assertEquals("HelloSpy", k.spies.find("com.hellospy")?.name)
        assertEquals("TheTruthSpy", k.spies.find("com.nome.trocado", listOf("31a6ececd97cf39bc4126b8745cd94a7c30bf81c"))?.name)
        assertNull(k.spies.find("com.whatsapp", listOf("61ED377E85D386A8DFEE6B864BD85B0BFAA5AF81"))) // chave de teste publica
    }

    @Test fun `lista recente soma com a embarcada e respeita sites populares`() {
        val k = Knowledge.shared; val host = "golpe-novo-de-hoje.com"
        assertFalse(k.isKnownPhishing(host))
        try {
            k.recentPhishing = PhishingList.load(PhishingList.parse((List(5_000) { "site$it.exemplo-golpe.com" } + host + "google.com").joinToString("\n").byteInputStream())!!)
            assertTrue(k.isKnownPhishing(host)); assertTrue(k.isKnownPhishing("pp-verify-help.com")); assertFalse(k.isKnownPhishing("google.com"))
        } finally { k.recentPhishing = null }
    }

    @Test fun `lista baixada so e aceita se parecer inteira`() {
        fun text(n: Int, junk: Int = 0) = (List(n) { "site$it.exemplo-golpe.com" } + List(junk) { "<html> erro $it" }).joinToString("\n").byteInputStream()
        val ok = assertNotNull(PhishingList.parse(text(60_000)))
        assertTrue("site42.exemplo-golpe.com" in PhishingList.load(ok))
        assertNull(PhishingList.parse(text(500)), "arquivo cortado")
        assertNull(PhishingList.parse(text(60_000, 40_000)), "conteudo estranho")
    }
}
