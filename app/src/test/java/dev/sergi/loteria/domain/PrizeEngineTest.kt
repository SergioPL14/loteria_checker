package dev.sergi.loteria.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PrizeEngineTest {
    private fun drawTable(
        gordo: Int? = null,
        segundo: Int? = null,
        tercero: Int? = null,
        cuartoA: Int? = null,
        cuartoB: Int? = null,
        quintos: List<Int?> = emptyList(),
        pedrea: List<Int> = emptyList(),
    ): DrawTable {
        require(quintos.size <= 8) { "At most 8 fifth prizes are supported" }
        val slots = arrayOfNulls<Int>(DrawTable.PRIMEROS_SIZE)
        slots[0] = gordo
        slots[1] = segundo
        slots[2] = tercero
        slots[3] = cuartoA
        slots[4] = cuartoB
        quintos.forEachIndexed { index, value -> slots[5 + index] = value }
        return DrawTable(
            primeros = slots.toList(),
            pedrea = pedrea,
            updatedAt = 0L,
            source = "unit-test",
        )
    }

    private fun award(
        category: Category,
        ordinal: Int,
        perDecimoCents: Long,
        scaledCents: Long = perDecimoCents,
    ): Award = Award(category, ordinal, Money(perDecimoCents), Money(scaledCents))

    private fun evaluate(
        draw: DrawTable,
        number: Int,
        playedCents: Long = Money.DECIMO_PRICE_CENTS,
    ): List<Award> = PrizeEngine.evaluate(draw, number, playedCents)

    @Test
    fun `exact major prizes pay the right category, ordinal and amount`() {
        val table = drawTable(
            gordo = 12340,
            segundo = 23456,
            tercero = 34567,
            cuartoA = 45678,
            cuartoB = 56789,
            quintos = (10001..10008).toList(),
        )

        assertEquals(listOf(award(Category.GORDO, 0, 40_000_000)), evaluate(table, 12340))
        assertEquals(listOf(award(Category.SEGUNDO, 1, 12_500_000)), evaluate(table, 23456))
        assertEquals(listOf(award(Category.TERCERO, 2, 5_000_000)), evaluate(table, 34567))
        assertEquals(listOf(award(Category.CUARTO, 3, 2_000_000)), evaluate(table, 45678))
        assertEquals(listOf(award(Category.CUARTO, 4, 2_000_000)), evaluate(table, 56789))
        (10001..10008).forEachIndexed { index, number ->
            assertEquals(
                listOf(award(Category.QUINTO, 5 + index, 600_000)),
                evaluate(table, number),
            )
        }
    }

    @Test
    fun `approximation pays for slots 0 to 2 and accumulates with centena`() {
        val table = drawTable(gordo = 10000, segundo = 30000, tercero = 70000)

        assertEquals(
            listOf(award(Category.APROXIMACION, 0, 200_000)),
            evaluate(table, 9999),
        )
        assertEquals(
            listOf(
                award(Category.APROXIMACION, 0, 200_000),
                award(Category.CENTENA, 0, 10_000),
            ),
            evaluate(table, 10001),
        )
        assertEquals(
            listOf(award(Category.APROXIMACION, 1, 125_000)),
            evaluate(table, 29999),
        )
        assertEquals(
            listOf(
                award(Category.APROXIMACION, 1, 125_000),
                award(Category.CENTENA, 1, 10_000),
            ),
            evaluate(table, 30001),
        )
        assertEquals(
            listOf(award(Category.APROXIMACION, 2, 96_000)),
            evaluate(table, 69999),
        )
        assertEquals(
            listOf(
                award(Category.APROXIMACION, 2, 96_000),
                award(Category.CENTENA, 2, 10_000),
            ),
            evaluate(table, 70001),
        )
    }

    @Test
    fun `approximation never wraps around 00000 or 99999`() {
        assertEquals(emptyList<Award>(), evaluate(drawTable(gordo = 0), 99999))
        assertEquals(emptyList<Award>(), evaluate(drawTable(segundo = 0), 99999))
        assertEquals(emptyList<Award>(), evaluate(drawTable(tercero = 0), 99999))
        assertEquals(emptyList<Award>(), evaluate(drawTable(gordo = 99999), 0))
        assertEquals(emptyList<Award>(), evaluate(drawTable(segundo = 99999), 0))
        assertEquals(emptyList<Award>(), evaluate(drawTable(tercero = 99999), 0))

        assertEquals(
            listOf(
                award(Category.APROXIMACION, 0, 200_000),
                award(Category.CENTENA, 0, 10_000),
            ),
            evaluate(drawTable(gordo = 1), 0),
        )
        assertEquals(
            listOf(
                award(Category.APROXIMACION, 2, 96_000),
                award(Category.CENTENA, 2, 10_000),
            ),
            evaluate(drawTable(tercero = 99998), 99999),
        )
    }

    @Test
    fun `exact major suppresses its own block extras but keeps other slots extras`() {
        val table = drawTable(gordo = 12345, segundo = 12344)
        assertEquals(
            listOf(
                award(Category.GORDO, 0, 40_000_000),
                award(Category.APROXIMACION, 1, 125_000),
                award(Category.CENTENA, 1, 10_000),
            ),
            evaluate(table, 12345),
        )

        val fourth = drawTable(gordo = 12345, cuartoA = 12344, pedrea = listOf(12344))
        assertEquals(
            listOf(
                award(Category.APROXIMACION, 0, 200_000),
                award(Category.CENTENA, 0, 10_000),
                award(Category.CUARTO, 3, 2_000_000),
            ),
            evaluate(fourth, 12344),
        )
    }

    @Test
    fun `fourth prize block combines both slots and pays centena once`() {
        val sharedCentena = drawTable(cuartoA = 11111, cuartoB = 11122)
        assertEquals(listOf(award(Category.CUARTO, 3, 2_000_000)), evaluate(sharedCentena, 11111))
        assertEquals(listOf(award(Category.CUARTO, 4, 2_000_000)), evaluate(sharedCentena, 11122))
        assertEquals(listOf(award(Category.CENTENA, 3, 10_000)), evaluate(sharedCentena, 11133))

        val distinct = drawTable(cuartoA = 11111, cuartoB = 22222)
        assertEquals(listOf(award(Category.CENTENA, 3, 10_000)), evaluate(distinct, 11199))
        assertEquals(listOf(award(Category.CENTENA, 4, 10_000)), evaluate(distinct, 22299))

        val onlyFourthB = drawTable(cuartoB = 22222)
        assertEquals(listOf(award(Category.CUARTO, 4, 2_000_000)), evaluate(onlyFourthB, 22222))
        assertEquals(listOf(award(Category.CENTENA, 4, 10_000)), evaluate(onlyFourthB, 22299))
    }

    @Test
    fun `fifth prizes stop at first exact hit and pay pedrea only when not exact`() {
        val table = drawTable(
            quintos = listOf(40000, 40000),
            pedrea = listOf(40000, 40001),
        )
        assertEquals(listOf(award(Category.QUINTO, 5, 600_000)), evaluate(table, 40000))
        assertEquals(listOf(award(Category.PEDREA, 0, 10_000)), evaluate(table, 40001))
    }

    @Test
    fun `pedrea is suppressed for every exact major prize`() {
        val majors = listOf(
            11001, 22002, 33003, 44004, 55005,
            66006, 67007, 68008, 69009, 70010, 71011, 72012, 73013,
        )
        val table = drawTable(
            gordo = majors[0],
            segundo = majors[1],
            tercero = majors[2],
            cuartoA = majors[3],
            cuartoB = majors[4],
            quintos = majors.drop(5),
            pedrea = majors + 12321,
        )
        for (number in majors) {
            val awards = evaluate(table, number)
            assertFalse(
                "unexpected pedrea for exact major $number: $awards",
                awards.any { it.category == Category.PEDREA },
            )
        }
        val pedreaAwards = evaluate(table, 12321).filter { it.category == Category.PEDREA }
        assertEquals(listOf(award(Category.PEDREA, 0, 10_000)), pedreaAwards)
    }

    @Test
    fun `reintegro pays only through the first-prize else branch`() {
        val table = drawTable(gordo = 12342, segundo = 98765, tercero = 11119)

        assertEquals(listOf(award(Category.REINTEGRO, 0, 2_000)), evaluate(table, 55552))
        assertEquals(listOf(award(Category.GORDO, 0, 40_000_000)), evaluate(table, 12342))
        assertEquals(emptyList<Award>(), evaluate(table, 44415))
    }

    @Test
    fun `centena and terminacion treat numbers as five-digit values`() {
        assertEquals(
            listOf(award(Category.CENTENA, 0, 10_000)),
            evaluate(drawTable(gordo = 93), 19),
        )
        assertEquals(
            listOf(award(Category.CENTENA, 1, 10_000)),
            evaluate(drawTable(gordo = 10001, segundo = 99900), 99950),
        )
        assertEquals(
            listOf(award(Category.CENTENA, 2, 10_000)),
            evaluate(drawTable(gordo = 10001, tercero = 77700), 77750),
        )
        assertEquals(
            listOf(award(Category.TERMINACION, 2, 10_000)),
            evaluate(drawTable(tercero = 77705), 5),
        )
    }

    @Test
    fun `overlapping categories accumulate in RTVE order`() {
        val table = drawTable(gordo = 12345, segundo = 12343, tercero = 99999)
        assertEquals(
            listOf(
                award(Category.APROXIMACION, 0, 200_000),
                award(Category.CENTENA, 0, 10_000),
                award(Category.APROXIMACION, 1, 125_000),
                award(Category.CENTENA, 1, 10_000),
            ),
            evaluate(table, 12344),
        )

        val sameEnding = drawTable(gordo = 12377, segundo = 23477, tercero = 34577)
        assertEquals(
            listOf(
                award(Category.TERMINACION, 0, 10_000),
                award(Category.REINTEGRO, 0, 2_000),
                award(Category.TERMINACION, 1, 10_000),
                award(Category.TERMINACION, 2, 10_000),
            ),
            evaluate(sameEnding, 99977),
        )
    }

    @Test
    fun `played amount scales each award with integer arithmetic`() {
        val table = drawTable(gordo = 12340, segundo = 30000)

        assertEquals(
            listOf(award(Category.APROXIMACION, 1, 125_000, scaledCents = 62_562)),
            evaluate(table, 29999, playedCents = 1001),
        )
        assertEquals(
            listOf(award(Category.APROXIMACION, 1, 125_000, scaledCents = 0)),
            evaluate(table, 29999, playedCents = 0),
        )
        assertEquals(
            listOf(award(Category.APROXIMACION, 1, 125_000, scaledCents = 250_000)),
            evaluate(table, 29999, playedCents = 4000),
        )
        assertEquals(
            listOf(award(Category.GORDO, 0, 40_000_000, scaledCents = 20_000_000)),
            evaluate(table, 12340, playedCents = 1000),
        )
        assertEquals(
            listOf(award(Category.GORDO, 0, 40_000_000, scaledCents = 10_000_000)),
            evaluate(table, 12340, playedCents = 500),
        )
    }

    @Test
    fun `null slots are skipped and raw overload matches DrawTable overload`() {
        val onlyPedrea = drawTable(pedrea = listOf(82))
        assertEquals(listOf(award(Category.PEDREA, 0, 10_000)), evaluate(onlyPedrea, 82))

        val primeros = listOf(
            79432, 70048, 90693, 78477, 25508, 23112,
            null, null, null, null, null, null, null,
        )
        val pedrea = listOf(79, 82)
        val table = DrawTable(primeros, pedrea, updatedAt = 0L, source = "raw")
        for (number in listOf(79431, 70048, 90692, 82, 12345)) {
            assertEquals(
                PrizeEngine.evaluate(table, number, Money.DECIMO_PRICE_CENTS),
                PrizeEngine.evaluate(primeros, pedrea, number, Money.DECIMO_PRICE_CENTS),
            )
        }
    }

    @Test
    fun `invalid evaluation inputs are rejected`() {
        val valid = drawTable()
        assertThrows(IllegalArgumentException::class.java) {
            PrizeEngine.evaluate(valid, -1, 2_000)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PrizeEngine.evaluate(valid, 100_000, 2_000)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PrizeEngine.evaluate(valid, 0, -1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PrizeEngine.evaluate(List(12) { null }, emptyList(), 0, 2_000)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PrizeEngine.evaluate(List(13) { if (it == 0) 100_000 else null }, emptyList(), 0, 2_000)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PrizeEngine.evaluate(List(13) { null }, listOf(-1), 0, 2_000)
        }
    }

    @Test
    fun `draw table rejects invalid data`() {
        assertThrows(IllegalArgumentException::class.java) {
            DrawTable(List(12) { null }, emptyList(), 0L, "src")
        }
        assertThrows(IllegalArgumentException::class.java) {
            DrawTable(List(13) { if (it == 0) -1 else null }, emptyList(), 0L, "src")
        }
        assertThrows(IllegalArgumentException::class.java) {
            DrawTable(List(13) { if (it == 0) 100_000 else null }, emptyList(), 0L, "src")
        }
        assertThrows(IllegalArgumentException::class.java) {
            DrawTable(List(13) { null }, listOf(100_000), 0L, "src")
        }
        assertThrows(IllegalArgumentException::class.java) {
            DrawTable(List(13) { null }, emptyList(), -1L, "src")
        }
        assertThrows(IllegalArgumentException::class.java) {
            DrawTable(List(13) { null }, emptyList(), 0L, " ")
        }

        val empty = DrawTable(List(13) { null }, emptyList(), 0L, "src")
        assertTrue(empty.primeros.all { it == null })
        assertFalse(empty.isPedrea(0))
    }
}
