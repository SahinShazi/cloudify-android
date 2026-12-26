# Cloudify — Professional Uploader & Storage (Android)

A native Android app (Kotlin UI + Java networking) for uploading photos and
files, organizing them into type folders, previewing them in-app, and copying
shareable links. No WebView anywhere — every screen is native Android code.

**Download the app:** https://github.com/SahinShazi/cloudify-android/releases/download/v1.0.0/Cloudify-v1.0.0.apk

**Landing page:** `index.html` in this folder (also served via GitHub Pages).

## Features

- Email sign-up / sign-in (with name captured at registration), password reset,
  and an editable profile (name, profile picture, password update)
- Uploads: images up to 32 MB, other files up to 100 MB, multiple selection
- Auto-naming by type (`Photo 1`, `Video 1`, `Document 1`, …) and a
  file-manager Files tab with Photos / Videos / Audio / Documents / Others
  folders, search, rename, delete, and copy-link
- In-app preview: photos, video player, audio player, PDF pages, text files
- Offline library: previously loaded files and links stay available offline
- Home overview: totals, storage-by-type breakdown, recent uploads
- Light theme by default, with a dark theme toggle in the header

## Project layout

```
AndroidManifest.xml     app manifest (minSdk 26, targetSdk 34)
build.sh                reproducible build (aapt2 + javac + kotlinc + d8 + apksigner)
index.html              marketing landing page (APK download)
Cloudify-v1.0.0.apk     release APK (same file attached to the GitHub release)
assets/fonts/           Hind Siliguri fonts (Bengali UI text)
res/                    drawables, styles, launcher icon
src/com/cloudify/app/
  MainActivity.kt       all native UI, auth, tabs, profile, preview, history
  FirebaseRest.java     Firebase Auth + Realtime Database REST client
  UploadClient.java     ImgBB / Cloudinary multipart upload & delete
tools/                  (local only, git-ignored) bundled Kotlin 2.0.21 compiler
```

## Build from source

Requirements: JDK 21, Android SDK platform `android-34` (`android.jar` at
`~/.android-sdk/platforms/android-34/android.jar`), and Termux packages
`aapt2`, `d8`, `apksigner` — or the equivalent Android SDK build-tools.
A Kotlin compiler is expected at `tools/kotlinc` (see below) or on PATH
(`kotlinc` from the Termux `kotlin` package also works).

```bash
bash build.sh        # outputs build/CloudifyRedesign.apk (signed)
```

Notes:

- The build is plain `aapt2 + javac + kotlinc + d8 + apksigner` — no Gradle.
- `tools/kotlinc` is an optional bundled Kotlin 2.0.21 (large; not committed).
  Without it, the system `kotlinc` is used.
- Signing: `build.sh` uses `cloudify.jks` if present. The keystore is
  **never committed** — set `CLOUDIFY_KS_PASS` in your environment, or let the
  script generate a fresh local keystore on first run.

## Backend

The app talks to Firebase (Auth + Realtime Database) for accounts, settings
and upload metadata (`users/{uid}/uploads`, `users/{uid}/profile`,
`users/{uid}/api_settings`), ImgBB for images, and Cloudinary for other
files. Like most client apps, the Firebase web API key and the default
uploader keys are embedded in the app binary; treat the Firebase/Cloudinary
consoles as the place to restrict or rotate them.

## Security notes

- `*.jks` keystores and `tools/` are git-ignored and must stay out of git.
- Keep `CLOUDIFY_KS_PASS` out of the repo; pass it via the environment.
