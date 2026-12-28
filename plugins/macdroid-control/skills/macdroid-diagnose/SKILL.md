---
name: macdroid-diagnose
description: "Use when MacDroid ADB, paired HTTPS, screenshots, desktop MCP or Xcode workers fail, or when interpreting logs and permissions."
---

# Diagnose without changing state

Check the authorized connection and selected guest first. ADB USB and
wireless debugging use the same device serial selection. A paired HTTPS
server requires a reachable private route, token and certificate pin.
Never display credentials or expose ADB publicly.

Use the [local toolkit](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/tree/main/plugins/macdroid-control)
when installed on a compatible local host. The public skill cannot itself
connect a cloud session to a private phone. Use the actual
[CLI reference](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/command-reference.md).

- Check `status`, `guest-status`, `mcp-status macos` and `jobs`.
- A responsive desktop MCP does not prove the Xcode build worker is ready.
  Read `log JOB` and the [worker handoff guide](https://github.com/tarekwasfy01/MacDroid---Xcode-27-Runner-on-Android/blob/main/docs/development/guest-build-worker.md).
- A timeout can leave the original build running. Inspect the active job
  before restarting a worker or submitting another build.
- iOS panel screenshots require a connected iOS panel. macOS window capture
  requires a visible window and Screen Recording permission in the guest.
  Ask the user to approve operating-system permission prompts.
- For a failed build distinguish missing SDK or Metal components, signing,
  project errors, storage and bootstrap failures. Report the exact sanitized
  error and which checks actually ran.

Read the [support page](https://tarekwasfy01.github.io/MacDroid---Xcode-27-Runner-on-Android/macdroid-control/support.html)
for reporting issues. Do not include secrets or private project contents.
