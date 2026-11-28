package com.depthclock.lock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.depthclock.Prefs

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        LockService.sync(context)
    }
}
