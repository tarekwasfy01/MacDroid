# Poco Mac guest GPU fallback

## Device evidence

On 21 December 2026, wireless ADB identified the Poco as model `2201116PG`, Android 13 / API 33, Qualcomm `SM6375`, kernel `5.4.259-qgki-g1aae19a82e5d`, and 5,567,608 kB reported by `/proc/meminfo`.

The guest firmware is present. Starting the guest returned to the MacDroid home screen, which still showed **System files found** and **Start Mac**. A screen capture after the return was black while the app was in transition. `libikernel.so` remained alive with many child processes. This establishes that the firmware was not removed; it does not establish a successful macOS desktop boot.

## Upstream finding

The pinned iDroid v0.10 release documents supported-GPU requirements and warns that macOS remains experimental. Upstream issue [#3200](https://github.com/tiann/iDroid/issues/3200) reports the same `SM6375` / Snapdragon 695 / Adreno 619 combination. Its GPU logs show the system driver and bundled Turnip missing required Vulkan capabilities; upstream identifies CPU rendering as the available compatibility path.

## MacDroid change

When a Mac guest's GPU host cannot start and no explicit developer GPU request is present, MacDroid now records CPU rendering and continues the boot. The home screen reports when CPU compatibility rendering is selected. CPU rendering can be substantially slower.

Android resource linking and Java compilation succeeded for the source tree. The repository smoke suite passed using simulation fixtures. The fallback has not been installed or validated on the Poco: the current device APK predates this source change, and the repository packaging gate still requires a genuine Xcode 27 build. A black screen after a GPU host starts may require a separate guest or graphics fix; the automatic fallback only covers failure to start the GPU host.
