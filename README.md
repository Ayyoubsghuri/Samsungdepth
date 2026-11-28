# Depth Clock: an iOS-style lock screen for Samsung

A lock screen for Samsung (One UI) phones in the style of the iOS lock screen. The large glass clock sits **behind the subject of your photo**, and whatever music is playing appears as a glass Now Playing card with controls.

![Preview](docs/preview.png)

## Features
- **Depth effect.** Pick any photo. ML Kit Subject Segmentation (on-device, through Google Play services) cuts out the subject, and the clock is drawn between the photo and the subject.
- **Liquid Glass clock (Android 13+).** Each numeral is drawn by a GPU shader as a thick, clear glass slab. A distance field of the numerals tells every pixel how far it is from the edge, so the photo bends near the rims, the colours split slightly, the lit edges catch specular highlights and the far edges darken for thickness. White glass becomes glossy black glass on light photos. Older phones fall back to frosted glass.
- **iOS glass clock.** The tall condensed numerals have round colon dots. They are frosted glass: a blurred, brightened copy of the wallpaper with beveled light rims and a soft shadow. There are three styles (**Glass**, **Tinted** and **Solid**), five fonts (**Light**, **Regular** and **Bold** are Google Sans Flex at its narrowest, fully rounded setting, close to the iOS clock), and eight colours, including **Auto**, which picks a colour from the wallpaper. You can set the size, the position and the opacity.
- **Now Playing on the lock screen.** It works with the **Aurora** music player (the MusicPlayer repo). It shows the artwork, title and artist, a progress bar you can drag to seek, elapsed and remaining time, and previous, play/pause and next buttons. Tap the artwork or the title to unlock and open the player.
- **Photo placement like iOS.** The whole photo is kept. A new photo is automatically zoomed out so the subject starts about a quarter of the way down, leaving room for the clock, and the photo's edge colours fill the space above it. In Customize you can pinch and drag the photo, or tap **Fit subject** or **Fill screen**.
- **Readable on light photos.** On a light background the glass turns smoky and the date turns dark.
- **Auto style (default).** Light photos get a deep charcoal clock, as on iOS; dark or detailed photos get Liquid Glass.
- **iOS dimming.** The wallpaper is always slightly dimmed and muted, more toward the bottom (Customize › **Dim**). While music plays it dims a bit more so the player stands out, and the card is light frosted glass with a glossy edge.
- **Flashlight and camera buttons**, a home indicator, and **swipe up to unlock**.
- **Security is unchanged.** The screen is shown *over* Samsung's keyguard, so swiping up opens Samsung's own PIN, pattern or fingerprint unlock.

## Install and set up
1. Install `release/DepthClock-1.9.apk`.
2. Open **Depth Clock** and tap **Choose photo**. A photo with a clear subject and open sky behind the clock area works best.
3. Under **Permissions**, allow:
   - **Display over other apps**: required to show the lock screen.
   - **Album covers** ("Music and audio"), so the card can show the cover of the playing song.
   - **Unrestricted battery**, so One UI doesn't close the app.
4. Turn on **Use Depth Clock as lock screen**. Then lock the phone and wake it.

Tap the preview or **Customize** to edit the clock live: style, font, colour, size, position and depth.

## How it works
- `lock/LockService` is a small foreground service. When the screen turns off, it opens `lock/LockActivity` (`showWhenLocked`), so the lock screen is already in place when the phone wakes up.
- `ui/ClockPainter` turns the time into a path, stretches it to the chosen height, and paints the glass layers.
- `wallpaper/DepthProcessor` crops the photo to the screen and builds a soft-edged subject cut-out.
- `media/NowPlaying` connects to Aurora's public Media3 session. It doesn't use notification access, because Play Protect blocks sideloaded apps that ask for it.

## Build
`./gradlew assembleRelease` builds the APK. `./gradlew testDebugUnitTest` renders the lock screen screenshots in `app/build/screens/` (Robolectric).

The fonts are Google Sans Flex, Antonio, Oswald and Inter, all under the SIL OFL (see `licenses/`).
