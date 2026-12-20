package dev.oukitelmon.app

import android.app.Application

class OukitelApp : Application() {
    val hub by lazy { StationHub(this) }
}
