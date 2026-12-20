package dev.sergi.loteria.domain

/**
 * Prize numbers of one Christmas lottery draw.
 *
 * @property primeros the 13 major-prize slots in RTVE order: Gordo, second,
 *   third, the two fourth prizes, and the eight fifth prizes. A `null` slot
 *   has not been drawn yet.
 * @property pedrea published pedrea number list.
 * @property updatedAt epoch milliseconds of the last update.
 * @property source human-readable provenance of the data.
 */
data class DrawTable(
    val primeros: List<Int?>,
    val pedrea: List<Int>,
    val updatedAt: Long,
    val source: String,
) {
    init {
        require(primeros.size == PRIMEROS_SIZE) {
            "primeros must contain $PRIMEROS_SIZE slots, got ${primeros.size}"
        }
        require(primeros.all { it == null || it in 0..99_999 }) {
            "primeros values must be null or in 0..99999"
        }
        require(pedrea.all { it in 0..99_999 }) { "pedrea values must be in 0..99999" }
        require(updatedAt >= 0) { "updatedAt must not be negative: $updatedAt" }
        require(source.isNotBlank()) { "source must not be blank" }
    }

    private val pedreaSet: Set<Int> = pedrea.toSet()

    /** Returns whether [number] is in the published pedrea list. */
    fun isPedrea(number: Int): Boolean = number in pedreaSet

    companion object {
        const val PRIMEROS_SIZE = 13
        val NUMBER_RANGE = 0..99_999
    }
}
