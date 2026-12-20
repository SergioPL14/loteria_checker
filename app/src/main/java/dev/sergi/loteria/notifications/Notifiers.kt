package dev.sergi.loteria.notifications

/** Abstraction for prize notifications; reusable by live monitoring later. */
interface PrizeNotifier {
    fun notify(prize: PrizeWon): Boolean
}

/** Abstraction for major-prize announcements; reusable by live monitoring later. */
interface MajorNotifier {
    fun notify(major: MajorAnnouncement): Boolean
}

/** Abstraction for status/tracking notifications. */
interface StatusNotifier {
    fun notify(status: StatusNotice): Boolean
}

/** Formats and posts prize notifications through an injectable [NotificationSink]. */
class SpanishPrizeNotifier(
    private val sink: NotificationSink,
) : PrizeNotifier {
    override fun notify(prize: PrizeWon): Boolean = sink.post(
        AppNotification(
            channelId = NotificationChannelId.PREMIOS.id,
            tag = notificationTag(prize.simulated, prize.runId, prize.drawId),
            id = prize.eventKey.value.hashCode(),
            title = NotificationTexts.prizeTitle(prize),
            text = NotificationTexts.prizeText(prize),
        ),
    )
}

/** Formats and posts major announcements through an injectable [NotificationSink]. */
class SpanishMajorNotifier(
    private val sink: NotificationSink,
) : MajorNotifier {
    override fun notify(major: MajorAnnouncement): Boolean {
        val tag = notificationTag(major.simulated, major.runId, major.drawId)
        return sink.post(
            AppNotification(
                channelId = NotificationChannelId.PREMIOS.id,
                tag = tag,
                id = "$tag:major:${major.slot}:${major.number}".hashCode(),
                title = NotificationTexts.majorTitle(major),
                text = NotificationTexts.majorText(major),
            ),
        )
    }
}

/** Posts status/tracking notices through an injectable [NotificationSink]. */
class SpanishStatusNotifier(
    private val sink: NotificationSink,
) : StatusNotifier {
    override fun notify(status: StatusNotice): Boolean = sink.post(
        AppNotification(
            channelId = if (status.ongoing) {
                NotificationChannelId.SEGUIMIENTO.id
            } else {
                NotificationChannelId.ESTADO.id
            },
            tag = status.tag,
            id = status.id,
            title = status.title,
            text = status.text,
            ongoing = status.ongoing,
            autoCancel = !status.ongoing,
            onlyAlertOnce = status.ongoing,
        ),
    )
}

/** Notification tag: simulated runs use `SIM_<runId>`, live data uses `LIVE_<drawId>`. */
fun notificationTag(simulated: Boolean, runId: String?, drawId: String): String =
    if (simulated) "SIM_${runId ?: "run"}" else "LIVE_$drawId"
