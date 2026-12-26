package dev.sentinela.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Garante que o Kotlin calcula exatamente o que o Python treinou. */
class ModelParityTest {
    private val k = Knowledge.shared

    @Test fun `modelo de links bate com o Python`() {
        val rows = resource("url_golden.tsv").lines().filter { it.isNotBlank() }
        assertTrue(rows.size >= 300)
        for (row in rows) {
            val (host, p) = row.split('\t')
            assertEquals(p.toDouble(), k.urlModel.probability(HashedFeatures.host(host, k.urlModel.buckets)), 1e-4, host)
        }
    }

    @Test fun `modelo de mensagens bate com o Python`() {
        val rows = MiniJson.objects(resource("message_golden.json"))
        assertTrue(rows.size >= 200)
        for (o in rows) {
            val text = o.getValue("t")
            assertEquals(o.getValue("p").toDouble(), k.messageModel.probability(HashedFeatures.text(text, k.messageModel.buckets)), 1e-4, text)
        }
    }
}

internal fun resource(name: String) = checkNotNull(ModelParityTest::class.java.getResource("/$name")).readText()

/** Leitor mínimo para listas planas de objetos, só para os testes. */
internal object MiniJson {
    private val PAIR = Regex("\"(\\w+)\"\\s*:\\s*(?:\"((?:\\\\.|[^\"\\\\])*)\"|([-0-9.eE+]+))")
    private val ESC = Regex("\\\\(u[0-9a-fA-F]{4}|.)")
    fun objects(json: String): List<Map<String, String>> {
        val out = mutableListOf<MutableMap<String, String>>()
        for (m in PAIR.findAll(json)) {
            val key = m.groupValues[1]
            if (out.isEmpty() || key in out.last()) out += mutableMapOf<String, String>()
            out.last()[key] = m.groupValues[3].ifEmpty {
                ESC.replace(m.groupValues[2]) { e ->
                    when (val c = e.groupValues[1]) { "n" -> "\n"; "t" -> "\t"; "r" -> "\r"; "b" -> "\b"; "f" -> "\u000c"; else -> if (c.length == 5) c.drop(1).toInt(16).toChar().toString() else c }
                }
            }
        }
        return out
    }
}
