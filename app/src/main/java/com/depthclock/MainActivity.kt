package com.depthclock

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.depthclock.lock.LockActivity
import com.depthclock.lock.LockService
import com.depthclock.media.NowPlaying
import com.depthclock.media.Track
import com.depthclock.ui.Inter
import com.depthclock.ui.LockActions
import com.depthclock.ui.LockScreen
import com.depthclock.wallpaper.DepthProcessor
import com.depthclock.wallpaper.ScreenSize
import com.depthclock.wallpaper.WallpaperStore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /** Bumped on resume so permission rows re-check after a trip to Settings. */
    private var resumes by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { SetupScreen(resumes) }
    }

    override fun onStart() {
        super.onStart()
        NowPlaying.acquire(this)
    }

    override fun onResume() {
        super.onResume()
        resumes++
        LockService.sync(this)
    }

    override fun onStop() {
        NowPlaying.release()
        super.onStop()
    }
}

private val Bg = Color(0xFF0B0B0F)
private val CardBg = Color(0xFF17171D)
private val Green = Color(0xFF34C759)

@Composable
private fun SetupScreen(resumes: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val wallpaper by WallpaperStore.wallpaper.collectAsStateWithLifecycle()
    val clock by Prefs.clock.collectAsStateWithLifecycle()
    val options by Prefs.options.collectAsStateWithLifecycle()
    val track by NowPlaying.track.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    @Suppress("UNUSED_EXPRESSION") resumes // re-read permissions on every resume
    val overlay = Settings.canDrawOverlays(context)
    val audioPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE
    val covers = context.checkSelfPermission(audioPermission) == PackageManager.PERMISSION_GRANTED
    val auroraInstalled = remember(resumes) { NowPlaying.isPlayerInstalled(context) }
    val notifications = Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val battery = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        message = "Finding the subject…"
        scope.launch {
            val r = DepthProcessor.process(context, uri, options.setSystemWallpaper)
            busy = false
            // New photo: place it so the subject starts below the clock, like the iOS examples.
            WallpaperStore.wallpaper.value?.let { wp ->
                val (sw, sh) = ScreenSize.of(context)
                val s = com.depthclock.wallpaper.PhotoLayout.autoScale(wp, sw.toFloat(), sh.toFloat())
                Prefs.updateClock { it.copy(photoScale = s, photoX = 0f, photoY = 0f) }
            }
            message = when (r) {
                is DepthProcessor.Result.Done ->
                    if (r.subjectFound) "Done — the clock now sits behind the subject."
                    else "No clear subject found, so the clock will be in front. Try a photo with a person, animal or object."
                is DepthProcessor.Result.Failed -> r.message
            }
        }
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val audioRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    Column(
        Modifier
            .fillMaxSize()
            .background(Bg)
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text("Depth Clock", color = Color.White, fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 32.sp)
        Text(
            "An iOS-style lock screen with the clock tucked behind your photo, and your music on it.",
            color = Color.White.copy(0.6f), fontFamily = Inter, fontSize = 15.sp,
        )
        Spacer(Modifier.height(18.dp))

        // Live preview of the real lock screen, scaled down.
        val wp = wallpaper
        if (wp != null) {
            val (sw, sh) = remember { ScreenSize.of(context) }
            val density = LocalDensity.current
            val fullW = with(density) { sw.toDp() }
            val fullH = with(density) { sh.toDp() }
            val previewW = 200.dp
            val scale = previewW / fullW
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(previewW)
                    .aspectRatio(sw.toFloat() / sh)
                    .clip(RoundedCornerShape(26.dp))
                    .clickable { LockActivity.show(context, edit = true) },
                contentAlignment = Alignment.Center,
            ) {
                LockScreen(
                    wallpaper = wp, clock = clock, track = track, torchOn = false, editing = false,
                    actions = NoActions,
                    modifier = Modifier.requiredSize(fullW, fullH).graphicsLayer { scaleX = scale; scaleY = scale },
                )
                // Swallow touches so the preview isn't swipeable.
                Box(Modifier.matchParentSizeFix().clickable { LockActivity.show(context, edit = true) })
            }
            Spacer(Modifier.height(14.dp))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionButton("Choose photo", primary = true, enabled = !busy, modifier = Modifier.weight(1f)) {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            ActionButton("Customize", primary = false, enabled = !busy, modifier = Modifier.weight(1f)) {
                LockActivity.show(context, edit = true)
            }
        }
        if (busy || message != null) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(message.orEmpty(), color = Color.White.copy(0.75f), fontFamily = Inter, fontSize = 14.sp)
            }
        }

        Section("Lock screen")
        Card {
            ToggleRow(
                "Use Depth Clock as lock screen",
                if (overlay) "Shows every time the screen turns off" else "Allow \"Display over other apps\" first",
                checked = options.enabled && overlay,
                enabled = overlay,
            ) { v ->
                Prefs.updateOptions { it.copy(enabled = v) }
                LockService.sync(context)
            }
            ToggleRow(
                "Close on fingerprint / face unlock",
                "Off: like iOS, you still swipe up after unlocking",
                checked = options.closeOnBiometric,
            ) { v -> Prefs.updateOptions { it.copy(closeOnBiometric = v) } }
            ToggleRow(
                "Also set as Samsung lock wallpaper",
                "So the PIN screen shows the same photo",
                checked = options.setSystemWallpaper,
            ) { v -> Prefs.updateOptions { it.copy(setSystemWallpaper = v) } }
            Row(Modifier.fillMaxWidth().clickable { LockActivity.show(context) }.padding(vertical = 14.dp)) {
                Text("Preview lock screen", color = Color(0xFF0A84FF), fontFamily = Inter, fontSize = 16.sp)
            }
        }

        Section("Permissions")
        Card {
            PermissionRow("Display over other apps", "Needed to show the lock screen", overlay) {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                )
            }
            PermissionRow("Album covers", "\"Music and audio\", to show the cover of the playing song", covers) {
                audioRequest.launch(audioPermission)
            }
            if (Build.VERSION.SDK_INT >= 33) {
                PermissionRow("Notifications", "For the small \"Depth Clock is on\" notice", notifications) {
                    notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            PermissionRow("Unrestricted battery", "Stops One UI from closing the app", battery) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                    )
                }
            }
        }

        Section("Samsung tips")
        Text(
            (if (auroraInstalled) "• Music from the Aurora player shows on the lock screen with controls.\n"
            else "• Install the Aurora music player to see your music on the lock screen.\n") +
                "• Your PIN, pattern and fingerprint still protect the phone: swiping up opens Samsung's unlock.\n" +
                "• Best results: a photo with a clear subject (person, pet, car, rock…) in the lower half, and sky behind the clock.",
            color = Color.White.copy(0.6f), fontFamily = Inter, fontSize = 13.sp, lineHeight = 19.sp,
        )
        Spacer(Modifier.height(24.dp))
    }
}

private fun Modifier.matchParentSizeFix(): Modifier = this.fillMaxSize()

private object NoActions : LockActions {
    override fun unlock() {}
    override fun toggleTorch() {}
    override fun openCamera() {}
    override fun openPlayer(track: Track) {}
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(22.dp))
    Text(title.uppercase(), color = Color.White.copy(0.45f), fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(CardBg).padding(horizontal = 16.dp, vertical = 4.dp)
    ) { content() }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White.copy(if (enabled) 1f else 0.4f), fontFamily = Inter, fontSize = 16.sp)
            Text(subtitle, color = Color.White.copy(0.5f), fontFamily = Inter, fontSize = 13.sp)
        }
        Switch(
            checked = checked, enabled = enabled, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Green),
        )
    }
}

@Composable
private fun PermissionRow(title: String, subtitle: String, granted: Boolean, onAllow: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !granted, onClick = onAllow).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, null,
            tint = if (granted) Green else Color(0xFFFF9F0A), modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontFamily = Inter, fontSize = 16.sp)
            Text(subtitle, color = Color.White.copy(0.5f), fontFamily = Inter, fontSize = 13.sp)
        }
        if (!granted) {
            Box(Modifier.clip(CircleShape).background(Color(0xFF0A84FF)).padding(horizontal = 14.dp, vertical = 6.dp)) {
                Text("Allow", color = Color.White, fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun ActionButton(text: String, primary: Boolean, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (primary) Color.White else Color.White.copy(alpha = 0.12f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, color = if (primary) Color.Black else Color.White,
            fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
        )
    }
}
