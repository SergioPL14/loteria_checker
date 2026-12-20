package dev.sergi.loteria.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EventKeyTest {
    @Test
    fun `format is stable and zero pads the number`() {
        assertEquals(
            "navidad-2025:79432:GORDO:0",
            EventKey.forAward("navidad-2025", 79432, Category.GORDO, 0).value,
        )
        assertEquals(
            "navidad-2025:00082:PEDREA:0",
            EventKey.forAward("navidad-2025", 82, Category.PEDREA, 0).value,
        )
        assertEquals(
            "navidad-2025:00000:REINTEGRO:0",
            EventKey.forAward("navidad-2025", 0, Category.REINTEGRO, 0).value,
        )
        assertEquals(
            EventKey.forAward("navidad-2025", 82, Category.PEDREA, 0),
            EventKey.forAward("navidad-2025", 82, Category.PEDREA, 0),
        )
    }

    @Test
    fun `keys are unique across draw, number, category and ordinal`() {
        val draws = listOf("navidad-2025", "navidad-2026")
        val numbers = listOf(79432, 79431, 82)
        val categories = listOf(Category.GORDO, Category.APROXIMACION, Category.PEDREA)
        val ordinals = listOf(0, 1)

        val keys = buildList {
            for (draw in draws) {
                for (number in numbers) {
                    for (category in categories) {
                        for (ordinal in ordinals) {
                            add(EventKey.forAward(draw, number, category, ordinal).value)
                        }
                    }
                }
            }
        }

        assertEquals(2 * 3 * 3 * 2, keys.size)
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `invalid key inputs are rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            EventKey.forAward(" ", 1, Category.GORDO, 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EventKey.forAward("a:b", 1, Category.GORDO, 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EventKey.forAward("draw", -1, Category.GORDO, 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EventKey.forAward("draw", 100_000, Category.GORDO, 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            EventKey.forAward("draw", 1, Category.GORDO, -1)
        }
    }
}
