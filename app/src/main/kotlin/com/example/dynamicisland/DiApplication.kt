package com.example.dynamicisland

import android.app.Application
import com.example.dynamicisland.service.ShizukuBridge

class DiApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        ShizukuBridge.init(this)
    }
}
