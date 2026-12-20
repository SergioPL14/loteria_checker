package dev.sergi.loteria.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.sergi.loteria.R

/** Android-free notification payload posted through a [NotificationSink]. */
data class AppNotification(
    val channelId: String,
    val tag: String,
    val id: Int,
    val title: String,
    val text: String,
    val ongoing: Boolean = false,
    val autoCancel: Boolean = true,
    val onlyAlertOnce: Boolean = false,
)

/**
 * Injectable notification destination. Production uses
 * [AndroidNotificationSink]; JVM tests use an in-memory recorder.
 */
interface NotificationSink {
    fun post(notification: AppNotification): Boolean
}

fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED

/** Real Android sink backed by [NotificationManagerCompat]. */
class AndroidNotificationSink(
    context: Context,
) : NotificationSink {
    private val appContext = context.applicationContext

    @SuppressLint("MissingPermission")
    override fun post(notification: AppNotification): Boolean {
        if (!hasNotificationPermission(appContext)) return false
        val builder = NotificationCompat.Builder(appContext, notification.channelId)
            .setSmallIcon(R.drawable.ic_stat_loteria)
            .setContentTitle(notification.title)
            .setContentText(notification.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notification.text))
            .setPriority(
                if (notification.channelId == NotificationChannelId.PREMIOS.id) {
                    NotificationCompat.PRIORITY_HIGH
                } else {
                    NotificationCompat.PRIORITY_DEFAULT
                },
            )
            .setAutoCancel(notification.autoCancel)
            .setOngoing(notification.ongoing)
            .setOnlyAlertOnce(notification.onlyAlertOnce)

        return try {
            NotificationManagerCompat.from(appContext)
                .notify(notification.tag, notification.id, builder.build())
            true
        } catch (_: SecurityException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }
}
