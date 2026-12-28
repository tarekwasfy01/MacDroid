# MacDroid Control 1.3.0

Copyright (c) 2026 Tarek Wasfy. GPL-3.0-or-later.

Download the [single public submission ZIP](macdroid-control-1.3.0.zip).
It contains the skills, knowledge references, icon and OpenAI listing metadata.
The public ZIP is skills-only. Direct device control requires a separate local
shell or MCP connection with authorized access to the Android device.

## Local CLI and MCP

The repository includes the Mac-side runtime and all helper source under
[tools/cli](../../tools/cli/). From the repository root:

```sh
python3 plugins/macdroid-control/runtime/launch.py cli devices
python3 plugins/macdroid-control/runtime/launch.py cli -s DEVICE status
python3 plugins/macdroid-control/runtime/launch.py mcp
python3 plugins/macdroid-control/runtime/launch.py guest-mcp --mcp-target macos
```

Python 3.10+ and authorized ADB are required for USB or wireless ADB. For
paired HTTPS, set MACDROID_SERVER, MACDROID_TOKEN and MACDROID_CERT_PIN in
the trusted local environment. Never share credentials in chat.
The optional [local MCP configuration](tooling/local-mcp.example.json) is
an example for a local host. Set its paths to the actual repository location.
It is deliberately excluded from the public ZIP.

The local MCP provides connection checks, build submission, status, downloads,
screenshots, diagnostics and documentation search. A cloud-only ChatGPT
session cannot launch local processes or reach a private phone by importing
the skill ZIP. A hosted HTTPS MCP service would require separate deployment
and review.

## Maintain the single ZIP

```sh
python3 plugins/macdroid-control/package-public.py --output plugins/macdroid-control/macdroid-control-1.3.0.zip
(cd plugins/macdroid-control && shasum -a 256 macdroid-control-1.3.0.zip > SHA256SUMS.txt)
python3 -m unittest discover -s plugins/macdroid-control/tests -v
```

The public submission settings and policies are described in
[SUBMISSION.md](SUBMISSION.md) and on the
[public site](https://tarekwasfy01.github.io/MacDroid---Xcode-27-Runner-on-Android/macdroid-control/).
The publisher selected all available countries and no commerce.

For a local-only portable runtime bundle, the source preparation script can
also assemble the CLI and optional upstream tools into a temporary ZIP.
This is not a second published plugin version. Review upstream licenses before
redistributing binaries.

```sh
sh plugins/macdroid-control/tooling/fetch-tools.sh /tmp/macdroid-scrcpy
python3 plugins/macdroid-control/tooling/prepare.py --tools /tmp/macdroid-scrcpy --output /tmp/macdroid-local.zip
```

See [guest toolchains and release cleanup](../../docs/development/guest-toolchains-and-cleanup.md).
After the final release, verify retained artifacts and logs before cleaning
completed jobs and disposable project caches.
