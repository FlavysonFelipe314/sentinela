package dev.sentinela.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class QrAnalyzerTest {
    private val q = QrAnalyzer()
    private fun f(id: String, v: String) = id + "%02d".format(v.length) + v
    private fun pix(name: String = "PADARIA DO ZE", amount: String? = "12.50"): String {
        val body = f("00", "01") + f("26", f("00", "br.gov.bcb.pix") + f("01", "teste@exemplo.com")) + f("52", "0000") + f("53", "986") +
            (amount?.let { f("54", it) } ?: "") + f("58", "BR") + f("59", name) + f("60", "SAO PAULO") + f("62", f("05", "***")) + "6304"
        return body + "%04X".format(QrAnalyzer.crc16(body))
    }

    @Test fun `crc confere com o vetor padrao`() = assertEquals(0x29B1, QrAnalyzer.crc16("123456789"))

    @Test fun `pix valido mostra recebedor e valor`() {
        val r = q.analyze(pix())
        val p = assertIs<QrContent.Pix>(r.content)
        assertEquals(listOf("PADARIA DO ZE", "12.50", "teste@exemplo.com"), listOf(p.name, p.amount, p.key))
        assertEquals(RiskLevel.SAFE, r.verdict.level)
    }

    @Test fun `pix adulterado e perigoso`() =
        assertEquals(RiskLevel.DANGEROUS, q.analyze(pix().replace("PADARIA DO ZE", "PADARIA DO XX")).verdict.level)

    @Test fun `wifi aberta alerta e protegida nao`() {
        assertEquals(RiskLevel.SUSPICIOUS, q.analyze("WIFI:T:nopass;S:Cafe;;").verdict.level)
        val r = q.analyze("WIFI:S:Minha\\;Casa;T:WPA;P:segredo;;")
        assertEquals("Minha;Casa", assertIs<QrContent.Wifi>(r.content).ssid)
        assertEquals(RiskLevel.SAFE, r.verdict.level)
    }

    @Test fun `link dentro do qr`() {
        assertEquals(RiskLevel.DANGEROUS, q.analyze("HTTPS://NUBANK-PREMIO.TOP/RESGATE").verdict.level)
        assertIs<QrContent.Text>(q.analyze("Mesa 12").content)
        assertTrue(q.analyze("").verdict.reasons.isEmpty())
    }
}
