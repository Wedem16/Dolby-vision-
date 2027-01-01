package com.example

import android.app.Application
import com.example.data.local.ConversionRepository
import com.example.data.local.LumaDatabase

class AppContainer(application: Application) {
    private val database: LumaDatabase = LumaDatabase.getInstance(application)
    val conversionRepository: ConversionRepository = ConversionRepository(database.conversionDao())
}

class LumaHdrApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
