package com.aceflash.app

import android.app.Application
import com.aceflash.app.service.AceFlashCoordinator

class AceFlashApp : Application() {
    lateinit var coordinator: AceFlashCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        coordinator = AceFlashCoordinator(this)
    }
}
