package com.aceflash.app

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.aceflash.app.flash.AppLanguage
import com.aceflash.app.service.AceFlashCoordinator

class AceFlashApp : Application() {
    lateinit var coordinator: AceFlashCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        coordinator = AceFlashCoordinator(this)
        applySavedLocale(coordinator.settings.value.appLanguage)
    }

    fun applySavedLocale(lang: AppLanguage) {
        val desired = LocaleListCompat.forLanguageTags(lang.tag)
        val current = AppCompatDelegate.getApplicationLocales()
        val currentFirst = current.get(0)?.language
        val targetMatch = if (lang == AppLanguage.INDONESIAN) {
            currentFirst == "id" || currentFirst == "in"
        } else {
            currentFirst == "en"
        }
        if (current.isEmpty || !targetMatch) {
            AppCompatDelegate.setApplicationLocales(desired)
        }
    }
}
