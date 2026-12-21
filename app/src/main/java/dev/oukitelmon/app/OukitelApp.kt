package dev.oukitelmon.app

import android.app.Application

class OukitelApp : Application() {
    val hub by lazy { StationHub(this) }
    val updater by lazy { Updater(this, hub.scope) }

    override fun onCreate() {
        super.onCreate()
        updater.start()
    }
}
