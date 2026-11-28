package com.depthclock.lock

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.depthclock.Prefs
import com.depthclock.media.NowPlaying
import com.depthclock.media.Track
import com.depthclock.ui.EditPanel
import com.depthclock.ui.LockActions
import com.depthclock.ui.LockScreen
import com.depthclock.wallpaper.WallpaperStore

/**
 * The lock screen itself. It is shown over Samsung's keyguard (showWhenLocked), so the phone's
 * PIN/pattern/fingerprint security is untouched: swiping up asks the system to unlock.
 */
class LockActivity : ComponentActivity(), LockActions {

    private var editing by mutableStateOf(false)
    private var torchOn by mutableStateOf(false)
    private var torchCamera: String? = null
    private val cameraManager by lazy { getSystemService(CameraManager::class.java) }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCamera) torchOn = enabled
        }
    }

    private val unlockedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Unlocked by fingerprint/face while the lock screen was up.
            if (!editing && Prefs.options.value.closeOnBiometric) finishQuietly()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            hide(WindowInsetsCompat.Type.navigationBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        editing = intent.getBooleanExtra(EXTRA_EDIT, false)
        NowPlaying.acquire(this)
        val initial = WallpaperStore.ensureLoaded(this)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Back does nothing on a lock screen; in the editor it closes the editor.
                if (editing) finishQuietly()
            }
        })

        torchCamera = runCatching {
            cameraManager.cameraIdList.firstOrNull {
                cameraManager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
        cameraManager.registerTorchCallback(torchCallback, null)
        ContextCompat.registerReceiver(
            this, unlockedReceiver, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        setContent {
            val wallpaper by WallpaperStore.wallpaper.collectAsStateWithLifecycle()
            val clock by Prefs.clock.collectAsStateWithLifecycle()
            val track by NowPlaying.track.collectAsStateWithLifecycle()
            val wp = wallpaper ?: initial
            LockScreen(
                wallpaper = wp,
                clock = clock,
                track = track,
                torchOn = torchOn,
                editing = editing,
                actions = this,
                editPanel = {
                    EditPanel(
                        clock, hasSubject = wp.foreground != null, accent = wp.accent,
                        onAutoFit = { autoFit(wp) }, onDone = ::finishQuietly,
                    )
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        editing = intent.getBooleanExtra(EXTRA_EDIT, false)
    }

    override fun onDestroy() {
        cameraManager.unregisterTorchCallback(torchCallback)
        unregisterReceiver(unlockedReceiver)
        NowPlaying.release()
        super.onDestroy()
    }

    private fun autoFit(wp: com.depthclock.wallpaper.DepthWallpaper) {
        val d = window.decorView
        val s = com.depthclock.wallpaper.PhotoLayout.autoScale(wp, d.width.toFloat(), d.height.toFloat())
        Prefs.updateClock { it.copy(photoScale = s, photoX = 0f, photoY = 0f) }
    }

    override fun unlock() {
        if (editing) return finishQuietly()
        dismissKeyguardThen { finishQuietly() }
    }

    override fun toggleTorch() {
        val id = torchCamera ?: return
        runCatching { cameraManager.setTorchMode(id, !torchOn) }
    }

    override fun openCamera() {
        val km = getSystemService(KeyguardManager::class.java)
        val action = if (km.isKeyguardLocked) MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
        else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        runCatching { startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    override fun openPlayer(track: Track) {
        dismissKeyguardThen {
            val pi = track.sessionActivity
            val opened = pi != null && runCatching {
                if (Build.VERSION.SDK_INT >= 34) {
                    val opts = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                    )
                    pi.send(this, 0, null, null, null, null, opts.toBundle())
                } else pi.send()
            }.isSuccess
            if (!opened) packageManager.getLaunchIntentForPackage(track.packageName)?.let { startActivity(it) }
            finishQuietly()
        }
    }

    private fun dismissKeyguardThen(action: () -> Unit) {
        val km = getSystemService(KeyguardManager::class.java)
        if (!km.isKeyguardLocked) return action()
        if (Build.VERSION.SDK_INT >= 26) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = action()
            })
        }
    }

    private fun finishQuietly() {
        finish()
        if (Build.VERSION.SDK_INT >= 34) overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, android.R.anim.fade_out)
        else @Suppress("DEPRECATION") overridePendingTransition(0, android.R.anim.fade_out)
    }

    companion object {
        const val EXTRA_EDIT = "edit"

        fun show(context: Context, edit: Boolean = false) {
            context.startActivity(
                Intent(context, LockActivity::class.java)
                    .putExtra(EXTRA_EDIT, edit)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            )
        }
    }
}
