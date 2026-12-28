---
name: macdroid-install
description: "Use when installing or updating MacDroid on Android, downloading its APK, setting up USB or wireless ADB, or installing manually."
---

# Install MacDroid

Use the official [latest release](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/releases/latest).
Check its assets for the signed APK and AAB. Android installs the APK;
the AAB is for distribution through a store. Verify the release and checksum
when one is provided. Never substitute a third-party download mirror.

## USB or wireless ADB

1. Install [Android SDK Platform Tools](https://developer.android.com/tools/releases/platform-tools)
   on the computer. Enable Developer options and USB debugging on the Android
   device. Connect a data cable and approve the computer's debugging key.
2. Run `adb devices -l`. If multiple devices are listed, select the intended
   serial with `-s SERIAL`. An unauthorized device needs approval on its screen.
3. Download the APK from the release page. Run
   `adb -s SERIAL install -r /path/to/MacDroid.apk`. This preserves app data
   when the signing certificate matches. Stop if Android reports a signature
   mismatch or insufficient storage. Do not uninstall automatically.
4. Verify with `adb -s SERIAL shell pm path dev.macdroid.s21`. Open MacDroid
   from the launcher. For a wireless connection, pair using
   `adb pair IP:PAIRING_PORT` and the code displayed on the phone, then
   `adb connect IP:DEBUG_PORT`. The two ports can differ. Keep pairing codes
   private and use a trusted network.

## Manual installation

Download the APK on the Android device, open it from Downloads and approve
installation when prompted. If required, enable the install permission for
that specific browser or file manager in Android settings, then revoke it
after installation. Keep Play Protect and other security protections enabled.
Check available storage before installing guest images, which need additional
space beyond the APK. Follow MacDroid's on-device setup and use only software
and firmware you are authorized to obtain.

## Local toolkit

The [local plugin and CLI](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/tree/main/plugins/macdroid-control)
and its [source ZIP](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/plugins/macdroid-control/macdroid-control-1.2.1-source.zip)
are separate from this public skill. A host with local shell access can run
the toolkit after extraction. ChatGPT web cannot directly access a USB device
from these instructions alone. Ask for the actual host and device state before
running commands. Never request pairing secrets in chat.
