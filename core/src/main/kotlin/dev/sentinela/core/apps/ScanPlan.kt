package dev.sentinela.core.apps

import java.time.Duration
import java.time.LocalDateTime

/** Quando verificar os apps: escolha da pessoa. */
data class ScanPlan(val mode: Mode = Mode.ALWAYS, val periods: Set<Period> = setOf(Period.NIGHT)) {
    enum class Mode(val label: String) { ALWAYS("O tempo todo"), PERIODS("Em horários"), MANUAL("Só quando eu pedir") }
    enum class Period(val label: String, val hours: IntRange) { DAWN("Madrugada", 0..5), MORNING("Manhã", 6..11), AFTERNOON("Tarde", 12..17), NIGHT("Noite", 18..23) }

    /** O Android só permite acordar o app a cada 15 minutos; nos horários escolhidos, uma vez por período basta. */
    fun due(now: LocalDateTime, last: LocalDateTime?): Boolean = when (mode) {
        Mode.MANUAL -> false
        Mode.ALWAYS -> last == null || last.isAfter(now) || Duration.between(last, now).toMinutes() >= 14
        Mode.PERIODS -> periods.firstOrNull { now.hour in it.hours }?.let { p -> last == null || last.isAfter(now) || last.isBefore(now.toLocalDate().atTime(p.hours.first, 0)) } ?: false
    }
}
