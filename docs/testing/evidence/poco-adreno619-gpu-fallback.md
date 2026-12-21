# Poco Mac guest GPU fallback

## Device evidence

On 21 December 2026, wireless ADB identified the Poco as model `2201116PG`, Android 13 / API 33, Qualcomm `SM6375`, kernel `5.4.259-qgki-g1aae19a82e5d`, and 5,567,608 kB reported by `/proc/meminfo`.

The guest firmware is present. Starting the guest returned to the MacDroid home screen, which still showed **System files found** and **Start Mac**. A screen capture after the return was black while the app was in transition. `libikernel.so` remained alive with many child processes. This establishes that the firmware was not removed; it does not establish a successful macOS desktop boot.

## Upstream finding

The installed v0.10-based build's `gpu-probe.log` shows that the system Vulkan driver and bundled Turnip are both rejected. The guest log ends with the WindowServer aborting after 30 seconds: **“No suitable Metal devices present.”** CPU rendering alone cannot satisfy that Metal requirement. Upstream issue [#3200](https://github.com/tiann/iDroid/issues/3200) reports the same `SM6375` / Snapdragon 695 / Adreno 619 combination. The iDroid v0.11.0 release notes explicitly add Adreno 6xx support under Turnip by removing the required 16-bit storage feature that the Adreno 619 lacks ([release notes](https://idroid.run/releases/0.11.0/)).

## MacDroid change

MacDroid has an automatic CPU fallback when the Mac GPU host cannot start. The logs show that this does not solve macOS boot on this device because WindowServer requires a usable Metal device. MacDroid now pins iDroid v0.11.0 so its Turnip driver can provide the missing Adreno 619 capability.

The v0.11.0 source archive and official base APK checksums are verified. The v0.11.0 tree adapts cleanly with MacDroid's current preparation script. The first restart still used CPU rendering because the fallback choice persisted across APK updates; that mode bypassed Metal entirely. A new CLI control now clears CPU rendering and selects Turnip. With that setting, a fresh run shows `cpuRenderingSelected=false`, `guestState=running`, the GPU host listening, and active Metal pipeline creation on Adreno 619. This confirms the v0.11 GPU path is active and the guest no longer exits at the old “No suitable Metal devices” point. The Android screen capture is still black and no visible macOS desktop is confirmed yet; continue boot/display diagnosis before claiming a complete macOS start. Xcode 27 is not present or tested.
