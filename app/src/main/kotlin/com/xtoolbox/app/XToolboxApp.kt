package com.xtoolbox.app

import android.app.Application
import com.xtoolbox.app.di.AppContainer

class XToolboxApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
