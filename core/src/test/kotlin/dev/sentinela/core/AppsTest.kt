package dev.sentinela.core

import dev.sentinela.core.apps.*
import java.time.LocalDateTime
import kotlin.test.*

class AppsTest {
    private val a = AppAnalyzer.shared
    private fun facts(vararg p: String, hints: Set<Hint> = emptySet()) = ApkFacts(p.map { "android.permission.$it" }.toSet(), emptySet(), hints)
    private fun codes(f: ApkFacts, store: Boolean = false) = a.reasons(f, store).map { it.code }.toSet()

    @Test fun `modelo de apps da o mesmo resultado que no treino`() {
        val lines = javaClass.getResource("/app_parity.txt")!!.readText().trim().lines(); assertEquals(40, lines.size)
        for (l in lines) { val p = l.split('\t'); assertEquals(p[0].toFloat(), a.model.score(p.drop(1)), 0.01f) }
    }

    @Test fun `reconhece cada tipo pelas capacidades`() {
        assertContains(codes(facts("RECORD_AUDIO", "CAMERA", "ACCESS_FINE_LOCATION", "READ_CALL_LOG", "RECEIVE_BOOT_COMPLETED", "INTERNET")), "SPY_PROFILE")
        assertContains(codes(facts("SYSTEM_ALERT_WINDOW", "RECEIVE_BOOT_COMPLETED", hints = setOf(Hint.ADS))), "ADS")
        assertContains(codes(facts("REQUEST_INSTALL_PACKAGES", hints = setOf(Hint.LOADER))), "DROPPER")
        assertEquals(setOf("MINER"), codes(facts("CAMERA", hints = setOf(Hint.MINER)), store = true))
        assertEquals(emptySet(), codes(facts("CAMERA", "INTERNET")))
    }

    @Test fun `agenda respeita a escolha da pessoa`() {
        val t = LocalDateTime.of(2026, 12, 26, 14, 0); val p = ScanPlan(ScanPlan.Mode.PERIODS, setOf(ScanPlan.Period.AFTERNOON, ScanPlan.Period.DAWN))
        assertTrue(p.due(t, null)); assertTrue(p.due(t, t.minusHours(3))); assertFalse(p.due(t, t.minusHours(1))); assertFalse(p.due(t.plusHours(5), null))
        assertTrue(ScanPlan().due(t, t.minusMinutes(15))); assertFalse(ScanPlan().due(t, t.minusMinutes(5)))
        assertFalse(ScanPlan(ScanPlan.Mode.MANUAL).due(t, null))
    }
}
