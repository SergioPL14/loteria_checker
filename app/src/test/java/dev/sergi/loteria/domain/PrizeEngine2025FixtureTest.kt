package dev.sergi.loteria.domain

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrizeEngine2025FixtureTest {
    private val fixture = Fixture2025.data
    private val draw = DrawTable(
        primeros = fixture.primeros,
        pedrea = fixture.pedrea,
        updatedAt = 0L,
        source = "fixture_2025.json",
    )

    @Test
    fun `2025 fixture is complete and consistent`() {
        assertEquals("navidad-2025", fixture.drawId)
        assertEquals("2025-12-22", fixture.drawDate)
        assertEquals(2, fixture.reintegroDigit)
        assertEquals(
            listOf(
                79432, 70048, 90693, 78477, 25508, 23112, 60649,
                77715, 25412, 61366, 94273, 41716, 18669,
            ),
            fixture.primeros,
        )
        assertEquals(fixture.reintegroDigit, fixture.primeros[0]!! % 10)

        assertTrue("pedrea must be complete", fixture.pedreaComplete)
        assertEquals(1_794, fixture.pedrea.size)
        assertEquals(fixture.pedreaCount, fixture.pedrea.size)
        assertEquals(fixture.pedrea.size, fixture.pedrea.toSet().size)
        assertEquals("pedrea should be sorted", fixture.pedrea.sorted(), fixture.pedrea)
        assertTrue(fixture.pedrea.all { it in 0..99_999 })
        assertTrue(
            "major prize numbers must not appear in the pedrea",
            fixture.primeros.filterNotNull().none { it in fixture.pedrea },
        )

        assertTrue(
            "expected cases must cover at least 25 numbers",
            fixture.expected.size >= 25,
        )
        assertEquals(fixture.expected.size, fixture.expected.map { it.number }.toSet().size)
    }

    @Test
    fun `test resource copy matches the shipped asset`() {
        val asset = File("src/main/assets/fixture_2025.json")
        assertTrue("asset fixture not found at ${asset.absolutePath}", asset.isFile)
        assertEquals(asset.readText(Charsets.UTF_8), Fixture2025.rawText)
    }

    @Test
    fun `expected cases match the engine per decimo and scaled`() {
        val playedCents = fixture.expectedPlayedCents
        assertEquals(Money.DECIMO_PRICE_CENTS, playedCents)

        for (case in fixture.expected) {
            val actual = PrizeEngine.evaluate(draw, case.number, playedCents)
            val actualAwards = actual.map {
                Triple(it.category, it.ordinal, it.perDecimoCents.cents)
            }
            val expectedAwards = case.awards.map {
                Triple(it.category, it.ordinal, it.perDecimoCents)
            }
            assertEquals("awards for ${case.number}", expectedAwards, actualAwards)

            assertEquals(
                "total per decimo for ${case.number}",
                case.totalPerDecimoCents,
                case.awards.sumOf { it.perDecimoCents },
            )
            for (award in actual) {
                assertEquals(
                    "scaled amount for ${case.number}",
                    award.perDecimoCents,
                    award.scaledCents,
                )
            }
            assertEquals(
                "scaled total for ${case.number}",
                case.totalPerDecimoCents,
                actual.sumScaledCents().cents,
            )

            val keys = actual.map {
                EventKey.forAward(fixture.drawId, case.number, it.category, it.ordinal)
            }
            assertEquals("event keys for ${case.number}", keys.size, keys.toSet().size)
        }
    }

    @Test
    fun `all 100000 numbers match official 2025 category totals`() {
        val counts = mutableMapOf<Category, Int>()
        var totalPerDecimoCents = 0L

        for (number in PrizeEngine.MIN_NUMBER..PrizeEngine.MAX_NUMBER) {
            for (award in PrizeEngine.evaluate(draw, number, Money.DECIMO_PRICE_CENTS)) {
                counts[award.category] = (counts[award.category] ?: 0) + 1
                totalPerDecimoCents = Math.addExact(
                    totalPerDecimoCents,
                    award.perDecimoCents.cents,
                )
            }
        }

        val expectedCounts = mapOf(
            Category.GORDO to 1,
            Category.SEGUNDO to 1,
            Category.TERCERO to 1,
            Category.CUARTO to 2,
            Category.QUINTO to 8,
            Category.APROXIMACION to 6,
            Category.CENTENA to 495,
            Category.TERMINACION to 2_997,
            Category.REINTEGRO to 9_999,
            Category.PEDREA to 1_794,
        )
        assertEquals(expectedCounts, counts)
        assertEquals(140_000_000L, totalPerDecimoCents)
    }

    @Test
    fun `scaling the 2025 fixture to 1000 cents halves every award`() {
        val gordo = PrizeEngine.evaluate(draw, 79432, playedCents = 1_000L)
        assertEquals(
            listOf(Award(Category.GORDO, 0, Money(40_000_000), Money(20_000_000))),
            gordo,
        )

        val mixed = PrizeEngine.evaluate(draw, 70032, playedCents = 1_000L)
        assertEquals(listOf(10_000L, 2_000L, 10_000L), mixed.map { it.perDecimoCents.cents })
        assertEquals(listOf(5_000L, 1_000L, 5_000L), mixed.map { it.scaledCents.cents })
        assertEquals(11_000L, mixed.sumScaledCents().cents)
    }
}
