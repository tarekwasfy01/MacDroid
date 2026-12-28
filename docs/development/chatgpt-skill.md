# MacDroid Control

The repository has one [MacDroid Control source](../../plugins/macdroid-control/)
and one [public plugin ZIP](../../plugins/macdroid-control/macdroid-control-1.3.0.zip).
The ZIP contains skills, references, icon and OpenAI submission metadata.
The same source tree contains the optional local CLI and stdio MCP toolkit.

## Install and connect

Read the [Android installation guide](https://tarekwasfy01.github.io/MacDroid---Xcode-27-Runner-on-Android/macdroid-control/install.html).
For a local execution host, clone the repository, install Python 3.10+ and
Android Platform Tools, then run

```sh
python3 plugins/macdroid-control/runtime/launch.py cli devices
python3 plugins/macdroid-control/runtime/launch.py cli -s DEVICE status
python3 plugins/macdroid-control/runtime/launch.py mcp
```

The last command serves stdio JSON-RPC. Use the local MCP example in
`plugins/macdroid-control/tooling/local-mcp.example.json` with paths adjusted
for your checkout. The public skill does not establish a connection in
ChatGPT web. A remote MCP deployment requires its own HTTPS endpoint and
authentication. Never expose ADB or an unprotected build server publicly.

## Build and troubleshoot

Read the [workflow guide](workflows.md), [command reference](command-reference.md),
[worker handoff](guest-build-worker.md), [network access](../architecture/network-access.md)
and [guest toolchains and cleanup](guest-toolchains-and-cleanup.md).
Verify build results and retain release artifacts before cleaning temporary
jobs and caches. Signing and App Store acceptance require separate checks.

## Public submission

[Website](https://tarekwasfy01.github.io/MacDroid---Xcode-27-Runner-on-Android/macdroid-control/)
· [Privacy](https://tarekwasfy01.github.io/MacDroid---Xcode-27-Runner-on-Android/macdroid-control/privacy.html)
· [Terms](https://tarekwasfy01.github.io/MacDroid---Xcode-27-Runner-on-Android/macdroid-control/terms.html)
· [Support](https://tarekwasfy01.github.io/MacDroid---Xcode-27-Runner-on-Android/macdroid-control/support.html)

Rebuild the public ZIP with `python3 plugins/macdroid-control/package-public.py
--output plugins/macdroid-control/macdroid-control-1.3.0.zip` from the repository
root. See [submission checklist](../../plugins/macdroid-control/SUBMISSION.md).
