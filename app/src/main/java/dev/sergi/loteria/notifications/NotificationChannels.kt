package dev.sergi.loteria.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

/** Notification channel identifiers created when the app starts. */
object NotificationChannels {
    const val PREMIOS = "premios"
    const val ESTADO = "estado"
    const val SEGUIMIENTO = "seguimiento"

    fun create(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val premios = NotificationChannel(
            PREMIOS,
            "Premios",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Avisos de premios de tus décimos"
            enableVibration(true)
            enableLights(true)
        }

        val estado = NotificationChannel(
            ESTADO,
            "Estado",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Estado de sorteos y simulaciones"
            setSound(null, null)
            enableVibration(false)
        }

        val seguimiento = NotificationChannel(
            SEGUIMIENTO,
            "Seguimiento",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Seguimiento en curso del sorteo"
            setSound(null, null)
            enableVibration(false)
        }

        manager.createNotificationChannels(listOf(premios, estado, seguimiento))
    }
}

enum class NotificationChannelId(val id: String) {
    PREMIOS(NotificationChannels.PREMIOS),
    ESTADO(NotificationChannels.ESTADO),
    SEGUIMIENTO(NotificationChannels.SEGUIMIENTO),
}
