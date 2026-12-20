package dev.sergi.loteria.notifications

import dev.sergi.loteria.domain.Category
import dev.sergi.loteria.domain.EventKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationTextsTest {
    @Test
    fun `simulated major and prize wording matches the required Spanish format`() {
        val major = MajorAnnouncement(
            drawId = "navidad-2025",
            slot = 0,
            category = Category.GORDO,
            number = 79432,
            simulated = true,
            runId = "demo",
        )
        assertEquals(
            "[SIMULACIÓN] 1er premio (Gordo): 79432",
            NotificationTexts.majorTitle(major),
        )
        assertTrue(NotificationTexts.majorText(major).contains("Verifica en un punto de venta oficial."))

        val prize = PrizeWon(
            drawId = "navidad-2025",
            number = 79432,
            category = Category.GORDO,
            ordinal = 0,
            eventKey = EventKey.forAward("navidad-2025", 79432, Category.GORDO, 0),
            playedCents = 2_000L,
            perDecimoCents = 40_000_000L,
            scaledCents = 40_000_000L,
            simulated = true,
            runId = "demo",
        )
        assertEquals(
            "[SIMULACIÓN] ¡Premio! 79432 — 1º: 400.000 €",
            NotificationTexts.prizeTitle(prize),
        )
        assertTrue(NotificationTexts.prizeText(prize).contains("Verifica en un punto de venta oficial."))
    }

    @Test
    fun `live wording has no simulation prefix and uses zero padded numbers`() {
        val major = MajorAnnouncement(
            drawId = "navidad-2025",
            slot = 1,
            category = Category.SEGUNDO,
            number = 70048,
            simulated = false,
        )
        assertEquals("2º premio: 70048", NotificationTexts.majorTitle(major))

        val prize = PrizeWon(
            drawId = "navidad-2025",
            number = 119,
            category = Category.PEDREA,
            ordinal = 0,
            eventKey = EventKey.forAward("navidad-2025", 119, Category.PEDREA, 0),
            playedCents = 2_000L,
            perDecimoCents = 10_000L,
            scaledCents = 10_000L,
        )
        assertEquals("¡Premio! 00119 — Pedrea: 100 €", NotificationTexts.prizeTitle(prize))
        assertFalse(NotificationTexts.prizeTitle(prize).contains("SIMULACIÓN"))
    }

    @Test
    fun `notifier tags distinguish simulation runs from live draw`() {
        assertEquals("SIM_run-1", notificationTag(simulated = true, runId = "run-1", drawId = "navidad-2025"))
        assertEquals("LIVE_navidad-2025", notificationTag(simulated = false, runId = null, drawId = "navidad-2025"))
    }
}
