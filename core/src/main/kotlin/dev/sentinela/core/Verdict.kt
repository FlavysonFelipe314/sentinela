package dev.sentinela.core

enum class RiskLevel { SAFE, SUSPICIOUS, DANGEROUS }

/** Um motivo legível para o usuário. [weight] é a força da evidência, de 0 a 1. */
data class Reason(val code: String, val weight: Double, val message: String)

data class Verdict(val score: Double, val level: RiskLevel, val reasons: List<Reason>) {
    companion object {
        const val SUSPICIOUS_AT = 0.35
        const val DANGEROUS_AT = 0.70

        /** Noisy-OR: evidências independentes se somam sem nunca passar de 1. */
        fun of(reasons: List<Reason>): Verdict {
            val score = 1 - reasons.fold(1.0) { acc, r -> acc * (1 - r.weight.coerceIn(0.0, 1.0)) }
            val level = when {
                score >= DANGEROUS_AT -> RiskLevel.DANGEROUS
                score >= SUSPICIOUS_AT -> RiskLevel.SUSPICIOUS
                else -> RiskLevel.SAFE
            }
            return Verdict(score, level, reasons.sortedByDescending { it.weight })
        }
    }
}
