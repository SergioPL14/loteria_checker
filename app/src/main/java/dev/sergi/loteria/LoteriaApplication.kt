package dev.sergi.loteria

import android.app.Application
import dev.sergi.loteria.notifications.NotificationChannels

class LoteriaApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.create(this)
        container = AppContainer(this)
    }
}
