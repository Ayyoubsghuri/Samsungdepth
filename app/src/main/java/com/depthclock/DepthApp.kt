package com.depthclock

import android.app.Application
import com.depthclock.wallpaper.WallpaperStore

class DepthApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        WallpaperStore.init(this)
    }
}
