package dev.sentinela.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MessageAnalyzerTest {
    private val a = MessageAnalyzer()

    @Test fun `aviso legitimo de codigo nao alerta`() =
        assertEquals(RiskLevel.SAFE, a.analyze("Seu código é 771204. Não informe este código a ninguém.").verdict.level)

    @Test fun `falso parente pedindo pix`() =
        assertEquals(RiskLevel.DANGEROUS, a.analyze("Oi mãe, esse é meu número novo. Faz um pix de R$ 900 pra mim? Não conta pra ninguém").verdict.level)

    /** Mede o motor completo (regras + IA) e falha se a qualidade cair. */
    @Test fun `qualidade nos conjuntos manuais`() {
        // Probabilidades da rede calculadas pelo Python; a paridade do restante e testada em NeuralTest.
        val golden = MiniJson.objects(resource("neural_golden.json")).associate { it.getValue("t") to it.getValue("p").toDouble() }
        val a = MessageAnalyzer(neural = { golden[it] })
        for ((file, minRecall, maxFp) in listOf(Triple("holdout_pt.json", 0.9, 0.05), Triple("dev_pt.json", 0.9, 0.1), Triple("blind_pt.json", 0.8, 0.1), Triple("blind2_pt.json", 0.9, 0.1))) {
            val rows = MiniJson.objects(resource(file))
            val (scam, ham) = rows.partition { it["y"] == "1" }
            fun flagged(l: List<Map<String, String>>) = l.filter { a.analyze(it.getValue("t")).verdict.level != RiskLevel.SAFE }
            val recall = flagged(scam).size.toDouble() / scam.size
            val fp = flagged(ham).size.toDouble() / ham.size
            println("QUALIDADE $file: golpes detectados ${flagged(scam).size}/${scam.size}, falsos alarmes ${flagged(ham).size}/${ham.size}")
            (scam - flagged(scam).toSet()).forEach { println("  PERDEU: ${it["t"]}") }
            flagged(ham).forEach { println("  FALSO ALARME: ${it["t"]}") }
            assertTrue(recall >= minRecall, "recall $recall em $file")
            assertTrue(fp <= maxFp, "falso positivo $fp em $file")
        }
    }
}
