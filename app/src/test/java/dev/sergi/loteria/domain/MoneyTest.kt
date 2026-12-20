package dev.sergi.loteria.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyTest {
    @Test
    fun `money arithmetic uses exact cents`() {
        assertEquals(Money(1_250), Money(1_000) + Money(250))
        assertEquals(Money(750), Money(1_000) - Money(250))
        assertEquals(Money.ZERO, Money(0L))
        assertTrue(Money(2) > Money(1))
        assertEquals(
            listOf(Money(10), Money(20), Money(30)),
            listOf(Money(30), Money(10), Money(20)).sorted(),
        )
    }

    @Test
    fun `overflow in addition and scaling throws instead of wrapping`() {
        assertThrows(ArithmeticException::class.java) {
            Money(Long.MAX_VALUE) + Money(1)
        }
        assertThrows(ArithmeticException::class.java) {
            Money(Long.MAX_VALUE).scaledByPlayedCents(2_000)
        }
    }

    @Test
    fun `scaling matches RTVE formula and truncates toward zero`() {
        assertEquals(Money(40_000_000), Money(40_000_000).scaledByPlayedCents(2_000))
        assertEquals(Money(20_000_000), Money(40_000_000).scaledByPlayedCents(1_000))
        assertEquals(Money(80_000_000), Money(40_000_000).scaledByPlayedCents(4_000))
        assertEquals(Money.ZERO, Money(40_000_000).scaledByPlayedCents(0))
        // 125,000 * 1001 / 2000 = 62,562.5, truncated to 62,562 cents.
        assertEquals(Money(62_562), Money(125_000).scaledByPlayedCents(1_001))
        // 10,000 * 333 / 2000 = 1,665 exactly.
        assertEquals(Money(1_665), Money(10_000).scaledByPlayedCents(333))
    }

    @Test
    fun `negative played amount is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            Money(100).scaledByPlayedCents(-1)
        }
    }

    @Test
    fun `sumScaledCents adds scaled amounts not per decimo amounts`() {
        val awards = listOf(
            Award(Category.GORDO, 0, Money(40_000_000), Money(20_000_000)),
            Award(Category.CENTENA, 0, Money(10_000), Money(5_000)),
            Award(Category.REINTEGRO, 0, Money(2_000), Money(1_000)),
        )
        assertEquals(Money(20_006_000), awards.sumScaledCents())
        assertEquals(Money.ZERO, emptyList<Award>().sumScaledCents())
    }
}
