# Depth Clock: an iOS-style lock screen for Samsung

A lock screen for Samsung (One UI) phones in the style of the iOS lock screen. The large glass clock sits **behind the subject of your photo**, and whatever music is playing appears as a glass Now Playing card with controls.

![Preview](docs/preview.png)

## Features
- **Depth effect.** Pick any photo. ML Kit Subject Segmentation (on-device, through Google Play services) cuts out the subject, and the clock is drawn between the photo and the subject.
- **iOS glass clock.** The tall condensed numerals have round colon dots. They are frosted glass: a blurred, brightened copy of the wallpaper with beveled light rims and a soft shadow. There are three styles (**Glass**, **Tinted** and **Solid**), four fonts, and eight colours, including **Auto**, which picks a colour from the wallpaper. You can set the size, the position and the opacity.
- **Now Playing on the lock screen.** It works with any player that has a media session, including **Aurora** (the MusicPlayer repo), Spotify and YouTube Music. It shows the artwork, title and artist, a progress bar you can drag to seek, elapsed and remaining time, and previous, play/pause and next buttons. Tap the artwork or the title to unlock and open the player.
- **Flashlight and camera buttons**, a home indicator, and **swipe up to unlock**.
- **Security is unchanged.** The screen is shown *over* Samsung's keyguard, so swiping up opens Samsung's own PIN, pattern or fingerprint unlock.

## Install and set up
1. Install `release/DepthClock-1.0.apk`.
2. Open **Depth Clock** and tap **Choose photo**. A photo with a clear subject and open sky behind the clock area works best.
3. Under **Permissions**, allow:
   - **Display over other apps**: required to show the lock screen.
   - **Music on lock screen** (notification access). If it is greyed out, go to Settings › Apps › Depth Clock › ⋮ › **Allow restricted settings**. Android blocks this setting for apps installed from an APK until you do this.
   - **Unrestricted battery**, so One UI doesn't close the app.
4. Turn on **Use Depth Clock as lock screen**. Then lock the phone and wake it.

Tap the preview or **Customize** to edit the clock live: style, font, colour, size, position and depth.

## How it works
- `lock/LockService` is a small foreground service. When the screen turns off, it opens `lock/LockActivity` (`showWhenLocked`), so the lock screen is already in place when the phone wakes up.
- `ui/ClockPainter` turns the time into a path, stretches it to the chosen height, and paints the glass layers.
- `wallpaper/DepthProcessor` crops the photo to the screen and builds a soft-edged subject cut-out.
- `media/NowPlaying` follows the active media session through `MediaSessionManager`.

## Build
`./gradlew assembleRelease` builds the APK. `./gradlew testDebugUnitTest` renders the lock screen screenshots in `app/build/screens/` (Robolectric).

The fonts are Antonio, Oswald and Inter, all under the SIL OFL (see `licenses/`).
