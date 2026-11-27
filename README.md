# BendyLauncher

A Roku-style home screen for Google TV (built for the Onn 4K Pro).

- Big tiles for your apps (Netflix, Plex, YouTube, ...), using each app's TV banner
- Profiles with their own app order and hidden apps
- Edit mode: move tiles earlier/later, hide or show apps
- Clock, a fixed Settings tile, system clutter hidden by default
- Home button always returns to the grid

## Get the APK (no Android Studio needed)

1. Create a **public** GitHub repo and push this folder to its `main` branch.
2. Open the repo's **Actions** tab. The "Build APK" workflow runs on every push (about 3-5 min).
3. When it finishes, the APK is at:
   `https://github.com/<you>/<repo>/releases/download/latest/bendy-launcher.apk`
   (If the run fails, open it and copy the error log.)

## Install on the Onn with Downloader

1. Install **Downloader** (AFTVnews) from the Play Store on the TV.
2. Settings > Apps > Security & restrictions > Install unknown apps > allow Downloader.
3. Open Downloader, enter the APK URL above, then Install.

Updates: push a change, wait for the build, download the same URL again. It installs over the old version and keeps your profiles.

## Make it your home screen

First open it once (it appears in your app row as "BendyLauncher") and check everything works.
Then, from a PC with ADB connected to the TV (Developer options > Wireless debugging):

    adb connect <tv-ip>:5555
    adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx

Undo anytime:

    adb shell pm enable com.google.android.apps.tv.launcherx

## Notes

- `app/launcher.keystore` is a personal sideload signing key kept in the repo so every build is signed the same way. Do not reuse it for the Play Store.
- Netflix/Plex "continue watching" rows aren't possible: those apps don't expose that to third-party launchers.
