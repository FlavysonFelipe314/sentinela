package dev.sentinela.bench

import dev.sentinela.core.Reason
import dev.sentinela.core.apps.AppAnalyzer
import java.io.File

/** Analisa os APKs de uma pasta como se tivessem vindo de fora da loja. Uso: pasta [bits] */
fun main(args: Array<String>) {
    val out = java.io.PrintStream(System.out, true, "UTF-8"); val a = AppAnalyzer.shared
    for (f in File(args[0]).walk().filter { it.extension == "apk" }.sortedBy { it.name }) {
        val t = System.nanoTime(); val facts = a.read(f); val ms = (System.nanoTime() - t) / 1_000_000
        if (args.getOrNull(1) == "bits") { out.println(f.nameWithoutExtension + "\t%.4f".format(java.util.Locale.ROOT, a.model.score(facts.tokens))); continue }
        val v = AppAnalyzer.verdict(a.analyze(f, false) + Reason("SIDELOADED", AppAnalyzer.SIDELOADED, ""))
        out.println("%-10s %.2f IA %.2f %5d ms %s %s".format(v.level, v.score, a.model.score(facts.tokens), ms, f.nameWithoutExtension, v.reasons.map { it.code }))
    }
}
