package dev.sergi.loteria.ui.decimos

import dev.sergi.loteria.domain.Money
import dev.sergi.loteria.domain.formatEuro
import dev.sergi.loteria.domain.formatEuroInput
import dev.sergi.loteria.domain.formatLotteryNumber
import dev.sergi.loteria.ui.decimos.DecimoFormValidator.EuroParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DecimoFormValidatorTest {
    @Test
    fun `number accepts exactly five digits and preserves leading zeros`() {
        assertNull(DecimoFormValidator.validateNumber("00082"))
        assertNull(DecimoFormValidator.validateNumber("00000"))
        assertNull(DecimoFormValidator.validateNumber("99999"))

        assertEquals(82, DecimoFormValidator.parseNumber("00082"))
        assertEquals("00082", formatLotteryNumber(DecimoFormValidator.parseNumber("00082")))
        assertEquals(0, DecimoFormValidator.parseNumber("00000"))
        assertEquals(99_999, DecimoFormValidator.parseNumber("99999"))
    }

    @Test
    fun `number rejects short long and non numeric input`() {
        assertEquals(DecimoFormValidator.NUMBER_ERROR, DecimoFormValidator.validateNumber("82"))
        assertEquals(DecimoFormValidator.NUMBER_ERROR, DecimoFormValidator.validateNumber("0008"))
        assertEquals(DecimoFormValidator.NUMBER_ERROR, DecimoFormValidator.validateNumber("100000"))
        assertEquals(DecimoFormValidator.NUMBER_ERROR, DecimoFormValidator.validateNumber(""))
        assertEquals(DecimoFormValidator.NUMBER_ERROR, DecimoFormValidator.validateNumber("12a45"))
        assertEquals(DecimoFormValidator.NUMBER_ERROR, DecimoFormValidator.validateNumber(" 00082"))
    }

    @Test
    fun `amount parses euros with comma or dot using integer cents`() {
        fun cents(input: String): Long {
            val result = DecimoFormValidator.parseEuroInput(input)
            assertTrue("expected valid for '$input', got $result", result is EuroParseResult.Valid)
            return (result as EuroParseResult.Valid).cents
        }

        assertEquals(2_000L, cents("20"))
        assertEquals(2_050L, cents("20,5"))
        assertEquals(2_050L, cents("20.50"))
        assertEquals(2_050L, cents(" 20.5 "))
        assertEquals(500L, cents("5"))
        assertEquals(1L, cents("0,01"))
        assertEquals(99_999_999L, cents("999999.99"))
        assertEquals(2_000L, cents("020"))
    }

    @Test
    fun `amount rejects empty malformed zero and out of range input`() {
        assertEquals(
            DecimoFormValidator.AMOUNT_EMPTY_ERROR,
            (DecimoFormValidator.parseEuroInput("") as EuroParseResult.Invalid).message,
        )
        val formatErrorInputs = listOf("abc", "-20", "20,", ",5", "20,555", "20.5.0", "20,5,0", "1 20")
        for (input in formatErrorInputs) {
            val result = DecimoFormValidator.parseEuroInput(input)
            assertTrue("expected format error for '$input', got $result", result is EuroParseResult.Invalid)
            assertEquals(
                "message for '$input'",
                DecimoFormValidator.AMOUNT_FORMAT_ERROR,
                (result as EuroParseResult.Invalid).message,
            )
        }

        val rangeErrorInputs = listOf("0", "0,00", "1000000", "9999999.99")
        for (input in rangeErrorInputs) {
            val result = DecimoFormValidator.parseEuroInput(input)
            assertTrue("expected range error for '$input', got $result", result is EuroParseResult.Invalid)
            assertEquals(
                "message for '$input'",
                DecimoFormValidator.AMOUNT_RANGE_ERROR,
                (result as EuroParseResult.Invalid).message,
            )
        }
    }

    @Test
    fun `comment allows up to 200 characters and normalizes blank to null`() {
        assertNull(DecimoFormValidator.validateComment(""))
        assertNull(DecimoFormValidator.validateComment("a".repeat(200)))
        assertEquals(
            DecimoFormValidator.COMMENT_ERROR,
            DecimoFormValidator.validateComment("a".repeat(201)),
        )
        assertNull(DecimoFormValidator.normalizeComment("   "))
        assertEquals("Mi décimo", DecimoFormValidator.normalizeComment("  Mi décimo  "))
    }

    @Test
    fun `euro formatting groups thousands without floating point`() {
        assertEquals("0 €", formatEuro(0L))
        assertEquals("20 €", formatEuro(2_000L))
        assertEquals("40,50 €", formatEuro(4_050L))
        assertEquals("400.000 €", formatEuro(40_000_000L))
        assertEquals("1.000.000,01 €", formatEuro(100_000_001L))

        assertEquals("20", formatEuroInput(2_000L))
        assertEquals("20,50", formatEuroInput(2_050L))
        assertEquals("00082", formatLotteryNumber("82"))
        assertEquals("00082", formatLotteryNumber(82))
    }

    @Test
    fun `amount presets and parsed stake scale prizes with integer arithmetic`() {
        assertEquals(listOf(500L, 1_000L, 2_000L, 5_000L), DecimoFormValidator.AMOUNT_PRESETS_CENTS)
        assertEquals(2_000L, DecimoFormValidator.DEFAULT_AMOUNT_CENTS)
        assertEquals(Money(2_000L), DecimoFormValidator.DEFAULT_AMOUNT)

        val stakeCents = (DecimoFormValidator.parseEuroInput("50") as EuroParseResult.Valid).cents
        assertEquals(5_000L, stakeCents)

        // Gordo pays 400.000 EUR per full 20 EUR decimo; 50 EUR scales to 2.5x.
        val scaledGordo = Money(40_000_000L).scaledByPlayedCents(stakeCents)
        assertEquals(Money(100_000_000L), scaledGordo)
        assertEquals("1.000.000 €", formatEuro(scaledGordo.cents))

        val scaledReintegro = Money(2_000L).scaledByPlayedCents(stakeCents)
        assertEquals(Money(5_000L), scaledReintegro)
    }
}
