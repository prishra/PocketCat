# Pocket Cat 🐱: a pet cat that lives on top of your phone

A little cat that walks along the bottom of your screen **on top of every app**.
It sits, walks around and takes naps by itself.

| You do | The cat does |
|---|---|
| nothing | walks, sits (blinks, flicks its tail, twitches an ear), falls asleep (Zzz) |
| **tap** it | jumps up with a heart ❤️ (wakes up if it was sleeping) |
| **drag** it | dangles from your finger with wide eyes |
| **flick** it | gets thrown, bounces off the screen edges, lands with a squash |

It runs in the background as a *foreground service* with a small notification
(**Hide / Show / Stop** buttons). It pauses while the screen is off to save battery.
You can pick the size and the fur colour (ginger, grey, black, cream) in the app.

`cat-poses-preview.png` shows every pose in every colour.

---

## How it works (the 5 Kotlin files)

```
app/src/main/java/com/pocketcat/
├── MainActivity.kt        settings screen: permissions, start/stop, size, colour
├── CatOverlayService.kt   background service: owns the floating window, runs the 60 fps loop
├── Cat.kt                 the cat's "brain": state machine (SIT/WALK/SLEEP/AIR/DRAGGED) + physics
├── CatView.kt             draws the cat with Canvas shapes, turns touches into tap/drag/throw
├── CatPalette.kt          fur colours
└── Prefs.kt               saves size and colour
```

**The key trick:** Android only lets a touch reach the app underneath if the touch lands
*outside* your overlay window. So the cat's window is exactly cat-sized, and the service
**moves that window** every frame (`WindowManager.updateViewLayout`). Everything outside the
cat keeps working normally.

The flow each frame (`CatOverlayService.tick`):
1. `cat.update(dt, screen bounds)`: the state machine decides what to do and moves `x, y`
2. the window is moved to `(x, y)`
3. `catView.invalidate()` redraws the pose (only 15×/s while sitting or sleeping, to save battery)

---

## Step 1: Turn the code into an APK (pick ONE option)

### Option A: Android Studio (on a laptop/PC)
1. Install **Android Studio** (free): https://developer.android.com/studio
2. Unzip this folder → Android Studio → **File ▸ Open** → choose the `PocketCat` folder.
3. Wait for "Gradle sync" to finish (the first time it downloads a lot, so use good internet).
   If it offers to upgrade the Android Gradle Plugin, you can say yes.
4. **Build ▸ Build App Bundle(s) / APK(s) ▸ Build APK(s)**.
5. Click **locate** in the popup. The file is `app/build/outputs/apk/debug/app-debug.apk`.
   *(Or plug in your phone with USB debugging on and press the green ▶ Run button. It installs directly.)*

### Option B: GitHub builds it for you (no Android Studio needed)
1. Make a free GitHub account → **New repository** (e.g. `PocketCat`).
2. Upload all files of this folder (keep the folder structure, including the hidden
   `.github/workflows/build-apk.yml`). Easiest is GitHub Desktop or
   `git init && git add . && git commit -m "Pocket Cat" && git push`.
3. Open the **Actions** tab. The "Build APK" job starts by itself (about 3–5 min).
4. When it shows a green ✓, open the run → **Artifacts** → download **PocketCat-apk** → unzip → `app-debug.apk`.

## Step 2: Install on your phone
1. Copy `app-debug.apk` to your phone (USB, Google Drive, Telegram to yourself…).
2. Tap it. Android will ask to **allow installing unknown apps** for that file manager or browser → allow → **Install**.
   (Play Protect may warn "unknown developer". Tap *More details → Install anyway*. It's your own app.)

## Step 3: First run
1. Open **Pocket Cat**.
2. Tap **1. Allow display over other apps** → find Pocket Cat → switch ON → go back.
   - **Greyed out / "Restricted setting"?** (Android 13+ does this for apps not from the Play Store.)
     Go to *Settings ▸ Apps ▸ Pocket Cat*, tap **⋮** (top-right) → **Allow restricted settings**, then try again.
3. Tap **2. Allow notifications** (optional, but it gives you the Hide/Stop buttons).
4. Tap **Start cat**, then press Home. Your cat is now walking on top of everything. 🎉

## Step 4: Keep it alive in the background
Many phones (Xiaomi/Redmi/POCO, Samsung, Realme, Oppo, Vivo) kill background apps aggressively.
If the cat disappears after a while:
- *Settings ▸ Apps ▸ Pocket Cat ▸ Battery* → **Unrestricted** / **No restrictions**
- Xiaomi/Redmi/POCO: also turn on **Autostart**, and under *Other permissions* allow
  **Display pop-up windows while running in the background**.
- Samsung: *Battery ▸ Background usage limits* → make sure Pocket Cat is not in "Sleeping apps".

---

## Make it your own (easy tweaks)

| Want to change… | Where |
|---|---|
| walking speed, jump height, gravity, throw strength | constants at the top of `Cat.kt` (`WALK_SPEED`, `JUMP_SPEED`, `GRAVITY`, `MAX_THROW`) |
| how long it sits / walks / sleeps | `lengthFor()` in `Cat.kt` |
| how often it falls asleep | `0.25f` in the `State.SIT` branch of `Cat.update()` |
| a new fur colour | add a `CatPalette(...)` in `CatPalette.kt` + a RadioButton in `activity_main.xml` |
| how it looks | the `draw…()` functions in `CatView.kt` (grid is 100 × 90, feet at y = 88) |
| new behaviour (e.g. chase, eat, purr) | add a value to `Cat.State`, handle it in `Cat.update()`, draw it in `CatView.onDraw()` |

Ideas for a version 2: start automatically after reboot (BOOT_COMPLETED receiver), a double-tap
"purr" with vibration, letting it sit on top of the keyboard, or swapping the Canvas drawing for
sprite-sheet PNG frames.

## Troubleshooting
- **"Start cat" does nothing** → the overlay permission isn't on (status box shows ❌). See Step 3.
- **Gradle sync fails in Android Studio** → *File ▸ Settings ▸ Build Tools ▸ Gradle ▸ Gradle JDK* → pick the bundled JBR (17 or 21).
- **The cat blocks a button I need** → drag it away, or Hide it from the notification.

Tech: Kotlin, no external libraries, minSdk 26 (Android 8.0) → targetSdk 35 (Android 15),
AGP 8.7.3, Gradle 8.11.1.
