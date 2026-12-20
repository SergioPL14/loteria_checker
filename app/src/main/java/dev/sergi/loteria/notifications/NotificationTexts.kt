package dev.sergi.loteria.notifications

import dev.sergi.loteria.domain.Category
import dev.sergi.loteria.domain.formatEuro
import dev.sergi.loteria.domain.formatLotteryNumber

/** Spanish notification and simulation-feed wording shared by all notifiers. */
object NotificationTexts {
    const val CHECK_OFFICIAL_POINT = "Verifica en un punto de venta oficial."

    fun prefix(simulated: Boolean): String = if (simulated) "[SIMULACIÓN] " else ""

    fun majorTitle(event: MajorAnnouncement): String {
        val prefix = prefix(event.simulated)
        return "$prefix${majorSlotLabel(event.slot)}: ${formatLotteryNumber(event.number)}"
    }

    fun majorText(@Suppress("UNUSED_PARAMETER") event: MajorAnnouncement): String =
        "Número premiado en el Sorteo de Navidad. $CHECK_OFFICIAL_POINT"

    fun prizeTitle(event: PrizeWon): String {
        val prefix = prefix(event.simulated)
        return "$prefix¡Premio! ${formatLotteryNumber(event.number)} — " +
            "${categoryLabel(event.category)}: ${formatEuro(event.scaledCents)}"
    }

    fun prizeText(event: PrizeWon): String {
        val number = formatLotteryNumber(event.number)
        return "Tu décimo $number tiene premio. $CHECK_OFFICIAL_POINT"
    }

    fun majorSlotLabel(slot: Int): String = when (slot) {
        0 -> "1er premio (Gordo)"
        1 -> "2º premio"
        2 -> "3er premio"
        3, 4 -> "4º premio"
        in 5..12 -> "5º premio"
        else -> "Premio"
    }

    fun categoryLabel(category: Category): String = when (category) {
        Category.GORDO -> "1º"
        Category.SEGUNDO -> "2º"
        Category.TERCERO -> "3º"
        Category.CUARTO -> "4º"
        Category.QUINTO -> "5º"
        Category.APROXIMACION -> "Aproximación"
        Category.CENTENA -> "Centena"
        Category.TERMINACION -> "Terminación"
        Category.REINTEGRO -> "Reintegro"
        Category.PEDREA -> "Pedrea"
    }
}
