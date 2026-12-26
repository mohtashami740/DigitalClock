<img src="screenshots/icon.png" width="96" alt="App icon" align="right">

# Digital Clock

A minimal, full-screen digital clock for Android (7.0+) that keeps the screen on.

## Download

**[⬇ Download the latest APK](https://github.com/mohtashami740/DigitalClock/releases/latest)** (Android 7.0 or newer)

On the release page, tap the `.apk` file under **Assets**, open it on your phone and allow
"Install unknown apps" when asked. New versions install over old ones and keep your settings.

<p>
  <img src="screenshots/landscape_24h.png" width="49%" alt="Landscape, 24-hour">
  <img src="screenshots/landscape_12h_amber.png" width="49%" alt="Landscape, 12-hour, amber">
</p>
<p>
  <img src="screenshots/segment_landscape.png" width="74%" alt="7-segment style, landscape">
  <img src="screenshots/segment_portrait.png" width="24%" alt="7-segment style, portrait">
</p>
<p>
  <img src="screenshots/portrait_long_zone.png" width="24%" alt="Portrait">
  <img src="screenshots/settings.png" width="24%" alt="Settings">
  <img src="screenshots/about.png" width="24%" alt="About">
</p>

### Digit styles
<img src="screenshots/digit_styles.png" width="100%" alt="Digit styles: modern, 7-segment thin, 7-segment thick, 7-segment LED">

**Binary**: every digit of the time is a column of dots worth 8, 4, 2 and 1 from top to bottom; the
lit dots add up to the digit. Below, 17:08:53 reads 1 = 1, 7 = 4+2+1, 0 = none, 8 = 8, 5 = 4+1 and
3 = 2+1. The ordinary digits under the columns, and the faint unlit dots, can be turned off.

<img src="screenshots/binary.png" width="74%" alt="Binary clock: columns of dots for 17:08:53 on a blue background">

### Visual effects
<img src="screenshots/effects.png" width="100%" alt="Visual effects: none, halo, diffusion, foggy glass, dirty glass, cracked glass, tinted glass, reflective glass">

### Rainy glass
The clock seen through a rain-covered window, animated:

<img src="screenshots/rainy_glass.gif" width="100%" alt="Rainy glass: drops sliding down the glass in front of a 7-segment LED clock">

<img src="screenshots/rainy_glass_stills.png" width="100%" alt="Left: drops near the digits take their colour. Right: after a longer shower, bent trails and traces of big drops">

<sub>Left: drops near the digits take on their colour. Right: after a longer shower, with bent trails and the traces of big drops.</sub>

#### How the rain is simulated
The rain is a small physics simulation (`Rain.kt`), not a video, so it never repeats:

- **Drops hang like pears.** Each drop has its own uneven, rounded outline, so no two look alike.
  Gravity pulls it down while the glass holds it back, so it hangs as a pear: wider at the bottom
  and pointed at the top, a little for small droplets and more for big drops. It darkens the glass
  behind it, gathers light in its lower part and has a thin bright rim and a highlight near the top.
- **Size decides motion.** Every drop follows one rule: small drops stay put; above a certain size a
  drop starts to run, sooner and faster the bigger it is. Now and then it catches on the glass and
  slows down for a moment, gently rather than stopping dead. New drops keep landing
  (more in heavy rain); when the glass is covered they land on drops already there, so drops grow
  and runners keep forming on the glass itself. Drops are kept small, as little drops look most real.
- **Touching drops merge, keeping their water.** Drops never overlap: when two touch, or land very close,
  they pull together into one at their common centre. A drop on glass is a spherical cap, so its
  volume grows with the cube of its size, and the merged size is ∛(r₁³ + r₂³). Two equal drops make
  one about 1.26× as wide, and a big drop barely grows from a small one.
- **Running drops collect water and shed it.** A running drop swallows the drops in its path and moves
  towards each one it takes in, so its path bends and zigzags, leaving a clear wet trail. Now and then
  it sheds a droplet, losing exactly that water; most droplets stay, a bigger one may run by itself.
- **Drops are lenses.** Each time the clock changes, it is turned into one small, upside-down image;
  every drop over the clock shows the piece of that image behind it, as a real drop shows the light
  behind it. Nearby drops also take on the digit colour. It follows the clock as it drifts for burn-in protection.
- **Light on the battery.** Resting drops away from the clock live in one image that is updated piece
  by piece (a swallowed drop is erased, a new one painted in); only running drops and drops over the
  clock are redrawn, about 30 times a second. Nothing runs while the screen is off.

The **Amount** slider sets the rain from a light drizzle to heavy rain. Automated tests check that drops
never overlap, that merging and shedding keep the water, that size decides motion, and that runners
keep forming.

## Features
- Full-screen (immersive) display; the digits scale to fill the screen.
- Five digit styles: modern thin font, italic 7-segment in thin, thick or glowing LED style (with optional faint unlit segments), or a binary clock (columns of dots worth 8, 4, 2, 1).
- Visual effects: halo, diffusion, foggy glass, dirty glass, cracked glass, tinted glass, reflective glass and animated rainy glass, with an adjustable amount and a live preview in Settings.
- Portrait shows hours over minutes; landscape shows `HH:mm` on one line.
- 12/24-hour format, optional seconds, date and time zone name.
- Date in the Gregorian, Islamic (Hijri), Chinese lunisolar, Hebrew or Solar Hijri (Persian) calendar, with an optional second calendar, the calendar's own language, the year, and a Hijri adjustment of ±2 days.
- Any time zone, independent of the phone's system zone.
- Digit and background colors: presets, a custom color picker, a swap button, and an adjustable brightness for the date line.
- Keep screen on, custom brightness (dim for night), burn-in protection (slow drift).
- Optional: keep the screen on only while charging (with an optional black, dimmed screen when unplugged), a battery level indicator, and use as Android screen saver (shows the clock while charging or docked).
- Optional: a padlock showing whether the phone is locked (PIN, pattern or password needed), and a blinking colon.
- Optional "show over lock screen".
- Orientation: auto / portrait / landscape.

Tap the clock to show the settings button. Style, effect and colors are under Settings → Appearance. Settings → About shows the version, build time and a link to this repository.

## Build
```
./gradlew assembleRelease
```
Output: `app/build/outputs/apk/release/app-release.apk`

For a quick installable test build:
```
./gradlew assembleDebug
```

### Releasing
New versions are published automatically: raise `versionCode` and `versionName` in
`app/build.gradle.kts`, add `release-notes/<versionName>.md`, and merge into `main`. The **Release**
workflow then runs the tests, builds and signs the APK, and publishes the GitHub release.
It needs the signing key as repository secrets; see `.github/workflows/release.yml`.

**Test builds**: every other branch gets its tests, screenshots and a test APK signed with the same
key (the **Test build** workflow). The APK is kept with the run and as the only file of the
`test-builds` branch; it installs over the current release.

### Signing a release
The signing key is not in this repository. To sign release builds, create `keystore/keystore.properties`:
```
storeFile=release.jks
storePassword=...
keyAlias=...
keyPassword=...
```
and put your keystore at `keystore/release.jks`. Without these, the release APK is unsigned.
Updates must be signed with the same key as the installed app.

## License
[MIT](LICENSE)
