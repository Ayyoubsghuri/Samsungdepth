package com.depthclock.media

import android.service.notification.NotificationListenerService

/**
 * Exists only so the user can grant "Notification access", which is what Android requires
 * before an app may read other apps' media sessions (title, artwork, play/pause...).
 * No notification content is read.
 */
class MediaListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        NowPlaying.start(this)
    }
}
