package com.vozlive

import android.app.Application
import com.vozlive.service.RelayNotification

class VozLiveApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RelayNotification.ensureChannel(this)
    }
}
