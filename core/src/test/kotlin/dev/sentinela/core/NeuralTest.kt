package dev.sentinela.core

import java.io.DataInputStream
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NeuralTest {
    private val vocab = File("../app/src/main/assets/neural/vocab.bin")

    @Test fun `tokenizador bate com o Hugging Face`() {
        assertTrue(vocab.exists(), "Rode: python ml/run.py prune")
        val tok = UnigramTokenizer(vocab.inputStream())
        val bad = MiniJson.objects(resource("tokens_golden.json")).filter { tok.encode(it.getValue("t")).joinToString(" ") != it["ids"] }
        bad.forEach { println("TOKENS ${it["t"]}\n  esperado ${it["ids"]}\n  obtido   ${tok.encode(it.getValue("t")).joinToString(" ")}") }
        assertEquals(0, bad.size)
        assertEquals(128, tok.encode("golpe ".repeat(500), 128).size)
    }

    @Test fun `classificador neural bate com o Python`() {
        val d = DataInputStream(checkNotNull(javaClass.getResourceAsStream("/embedding_golden.bin")))
        val e = FloatArray(384) { d.readFloat() }
        assertEquals(d.readFloat().toDouble(), NeuralHead.default.probability(e), 1e-4)
    }
}
