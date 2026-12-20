package dev.sergi.loteria.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

internal data class ExpectedAward(
    val category: Category,
    val ordinal: Int,
    val perDecimoCents: Long,
)

internal data class ExpectedCase(
    val number: Int,
    val awards: List<ExpectedAward>,
    val totalPerDecimoCents: Long,
)

internal data class Fixture2025Data(
    val drawId: String,
    val drawDate: String,
    val reintegroDigit: Int,
    val primeros: List<Int?>,
    val pedrea: List<Int>,
    val pedreaCount: Int,
    val pedreaComplete: Boolean,
    val expectedPlayedCents: Long,
    val expected: List<ExpectedCase>,
)

/** Loads the 2025 fixture copied to test resources from the shipped asset. */
internal object Fixture2025 {
    val rawText: String by lazy {
        val stream = checkNotNull(Fixture2025::class.java.classLoader?.getResourceAsStream("fixture_2025.json")) {
            "fixture_2025.json not found on the test classpath"
        }
        stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    val data: Fixture2025Data by lazy { parse(rawText) }

    private fun parse(text: String): Fixture2025Data {
        val root = Json.parseToJsonElement(text).jsonObject
        val draw = root.getValue("draw").jsonObject
        val expected = root.getValue("expected").jsonArray.map { caseElement ->
            val case = caseElement.jsonObject
            ExpectedCase(
                number = case.getValue("number").jsonPrimitive.int,
                awards = case.getValue("awards").jsonArray.map { awardElement ->
                    val award = awardElement.jsonObject
                    ExpectedAward(
                        category = Category.valueOf(award.getValue("category").jsonPrimitive.content),
                        ordinal = award.getValue("ordinal").jsonPrimitive.int,
                        perDecimoCents = award.getValue("perDecimoCents").jsonPrimitive.long,
                    )
                },
                totalPerDecimoCents = case.getValue("totalPerDecimoCents").jsonPrimitive.long,
            )
        }
        return Fixture2025Data(
            drawId = draw.getValue("id").jsonPrimitive.content,
            drawDate = draw.getValue("drawDate").jsonPrimitive.content,
            reintegroDigit = draw.getValue("reintegroDigit").jsonPrimitive.int,
            primeros = root.getValue("primeros").jsonArray.map { element ->
                if (element is JsonNull) null else element.jsonPrimitive.int
            },
            pedrea = root.getValue("pedrea").jsonArray.map { it.jsonPrimitive.int },
            pedreaCount = root.getValue("pedreaCount").jsonPrimitive.int,
            pedreaComplete = root.getValue("pedreaComplete").jsonPrimitive.boolean,
            expectedPlayedCents = root.getValue("expectedPlayedCents").jsonPrimitive.long,
            expected = expected,
        )
    }
}
