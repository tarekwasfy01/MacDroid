# MacDroid development

Use English for UI, CLI, documentation and tests. Preserve GPL attribution and upstream notices.

Run bash tests/test.sh with JDK 17 and Python 3 before committing. Android resource and Java compilation should also be checked when changing the app.

Keep signing keys, credentials, device data, proprietary Apple software, downloaded upstream archives and generated artifacts out of Git. Obtain the pinned iDroid source archive locally as described in upstream/iDroid/README.md.

The user requested APK and AAB packaging only after a genuine Xcode 27 build on the target. Simulation is explicitly labeled and cannot satisfy this requirement. Do not publish releases or upload apps to stores without authorization.

Track outstanding work in ROADMAP.md. Use focused commits and push verified changes to the private repository.
