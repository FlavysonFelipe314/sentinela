package dev.sentinela.core

import java.io.DataInputStream
import java.io.InputStream
import kotlin.math.exp
import kotlin.math.sqrt

/** Regressão logística com pesos int8. Inferência é uma soma: microssegundos, sem runtime de ML. */
class LinearModel private constructor(
    val buckets: Int,
    private val scale: Float,
    private val bias: Float,
    val warnAt: Float,
    val blockAt: Float,
    private val weights: ByteArray,
) {
    fun probability(features: IntArray): Double {
        if (features.isEmpty()) return 0.0
        var sum = 0L
        for (f in features) sum += weights[f]
        return 1 / (1 + exp(-(sum * scale.toDouble() / sqrt(features.size.toDouble()) + bias)))
    }

    companion object {
        fun load(stream: InputStream): LinearModel = DataInputStream(stream.buffered()).use { d ->
            val magic = ByteArray(4).also(d::readFully)
            require(String(magic) == "SNTL") { "Arquivo de modelo inválido" }
            require(d.readInt() == 1) { "Versão de modelo não suportada" }
            val n = d.readInt()
            require(n in 1..(1 shl 24)) { "Tamanho de modelo inválido" }
            LinearModel(n, d.readFloat(), d.readFloat(), d.readFloat(), d.readFloat(), ByteArray(n).also(d::readFully))
        }
    }
}
