package dev.sergi.loteria.simulation

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Complete 2025 draw fixture used by the offline simulation.
 *
 * [primeros] holds all 13 major-prize numbers in reveal order: Gordo, second,
 * third, the two fourth prizes, and the eight fifth prizes.
 */
data class SimulationFixture(
    val drawId: String,
    val drawDate: String,
    val reintegroDigit: Int,
    val primeros: List<Int>,
    val pedrea: List<Int>,
    val source: String,
) {
    init {
        require(drawId.isNotBlank()) { "drawId must not be blank" }
        require(reintegroDigit in 0..9) { "reintegroDigit must be in 0..9" }
        require(primeros.size == 13) { "primeros must contain 13 numbers, got ${primeros.size}" }
        require(primeros.all { it in 0..99_999 }) { "primeros values must be in 0..99999" }
        require(pedrea.isNotEmpty()) { "pedrea must not be empty" }
        require(pedrea.all { it in 0..99_999 }) { "pedrea values must be in 0..99999" }
        require(source.isNotBlank()) { "source must not be blank" }
    }
}

/** Loads and parses the shipped fixture; [parseJson] is JVM-testable. */
object Fixture2025Loader {
    const val ASSET_NAME = "fixture_2025.json"

    fun loadFromAssets(context: Context): SimulationFixture {
        val text = context.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        return parseJson(text)
    }

    fun parseJson(text: String): SimulationFixture {
        val root = Json.parseToJsonElement(text).jsonObject
        val draw = root.getValue("draw").jsonObject
        val primeros = root.getValue("primeros").jsonArray.map { it.jsonPrimitive.int }
        val pedrea = root.getValue("pedrea").jsonArray.map { it.jsonPrimitive.int }
        val pedreaCount = root.getValue("pedreaCount").jsonPrimitive.int
        val pedreaComplete = root.getValue("pedreaComplete").jsonPrimitive.boolean
        require(pedreaComplete) { "fixture pedrea is marked incomplete" }
        require(pedrea.size == pedreaCount) {
            "fixture pedrea count mismatch: ${pedrea.size} != $pedreaCount"
        }
        val provenance = root["provenance"]?.jsonObject
        val source = provenance?.get("sourceUrl")?.jsonPrimitive?.content
            ?.takeIf { it.isNotBlank() }
            ?: ASSET_NAME
        return SimulationFixture(
            drawId = draw.getValue("id").jsonPrimitive.content,
            drawDate = draw.getValue("drawDate").jsonPrimitive.content,
            reintegroDigit = draw.getValue("reintegroDigit").jsonPrimitive.int,
            primeros = primeros,
            pedrea = pedrea,
            source = source,
        )
    }
}
