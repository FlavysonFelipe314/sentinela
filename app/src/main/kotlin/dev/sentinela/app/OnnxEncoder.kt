package dev.sentinela.app

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import dev.sentinela.core.NeuralHead
import dev.sentinela.core.TextEncoder
import dev.sentinela.core.UnigramTokenizer
import java.io.File
import java.nio.LongBuffer
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sqrt

/** Roda o e5-small no aparelho. Libera a memória depois de um tempo parado, para o Android não encerrar o serviço. */
class OnnxEncoder(private val context: Context) : TextEncoder {
    private class Loaded(val session: OrtSession, val tokenizer: UnigramTokenizer)

    private var loaded: Loaded? = null
    private var failed = false
    private var release: ScheduledFuture<*>? = null
    private val timer = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "sentinela-ia").apply { isDaemon = true } }

    @Synchronized override fun embed(text: String): FloatArray? {
        if (failed) return null
        return try {
            release?.cancel(false)
            val m = loaded ?: load().also { loaded = it }
            run(m, m.tokenizer.encode("query: $text", MAX_TOKENS))
        } catch (e: Throwable) { // inclui UnsatisfiedLinkError e OutOfMemoryError: o app segue só com as regras
            Log.w("Sentinela", "Rede neural indisponível", e)
            failed = true; unload(); null
        } finally {
            if (loaded != null) release = timer.schedule(::unload, IDLE_SECONDS, TimeUnit.SECONDS)
        }
    }

    @Synchronized private fun unload() { runCatching { loaded?.session?.close() }; loaded = null }

    private fun load(): Loaded {
        val env = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2); setCPUArenaAllocator(false) }
        return Loaded(env.createSession(modelFile().path, options), UnigramTokenizer(context.assets.open("neural/vocab.bin")))
    }

    /** O ONNX Runtime precisa de um arquivo; a cópia é refeita quando o app é atualizado. */
    private fun modelFile(): File {
        val stamp = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val target = File(context.noBackupFilesDir, "e5-$stamp.onnx")
        if (!target.exists()) {
            context.noBackupFilesDir.listFiles { f -> f.name.startsWith("e5-") }?.forEach(File::delete)
            val part = File(context.noBackupFilesDir, "e5-part.onnx")
            context.assets.open("neural/e5-small-pt.onnx").use { i -> part.outputStream().use(i::copyTo) }
            check(part.renameTo(target)) { "Não foi possível preparar o modelo" }
        }
        return target
    }

    private fun run(m: Loaded, ids: IntArray): FloatArray {
        val env = OrtEnvironment.getEnvironment(); val shape = longArrayOf(1, ids.size.toLong())
        val values = mapOf("input_ids" to LongArray(ids.size) { ids[it].toLong() }, "attention_mask" to LongArray(ids.size) { 1 }, "token_type_ids" to LongArray(ids.size))
        val feed = m.session.inputNames.associateWith { OnnxTensor.createTensor(env, LongBuffer.wrap(values.getValue(it)), shape) }
        try {
            m.session.run(feed).use { out ->
                val b = (out[0] as OnnxTensor).floatBuffer
                val v = FloatArray(b.remaining() / ids.size)
                for (i in 0 until b.remaining()) v[i % v.size] += b.get(i)
                val norm = sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
                return FloatArray(v.size) { v[it] / norm }
            }
        } finally { feed.values.forEach(OnnxTensor::close) }
    }

    /** Compara este aparelho com os valores calculados no treino e mede a velocidade. */
    fun selfTest(): String {
        val rows = context.assets.open("neural/selftest.txt").bufferedReader().readLines().map { it.split('\t') }
        embed("aquecimento") ?: return "A rede neural não rodou neste aparelho. O app continua com as regras."
        val start = System.nanoTime()
        val worst = rows.maxOf { (p, t) -> abs(NeuralHead.default.probability(embed(t) ?: return "A rede neural parou durante o teste.") - p.toDouble()) }
        val ms = (System.nanoTime() - start) / 1_000_000 / rows.size
        return "${if (worst < 0.05) "IA funcionando corretamente" else "IA com resultado diferente do esperado"}. $ms ms por mensagem, diferença máxima de ${"%.1f".format(worst * 100)} pontos."
    }

    private companion object { const val MAX_TOKENS = 128; const val IDLE_SECONDS = 120L }
}
