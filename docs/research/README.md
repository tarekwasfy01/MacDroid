# Research index

MacDroid - XcodeServer explores remote Apple-platform build control from Android. Current platform requirements make on-device Xcode 27 an unverified backend: Apple requires Apple-silicon Macs, while the Poco host is Qualcomm Snapdragon. See the [Xcode hosting options](xcode-hosting-options.md) before treating the Android guest as a production Xcode worker.

- [Galaxy S21 feasibility](galaxy-s21-feasibility.md) records device and guest observations and their implications.
- [Guest storage strategy](storage-strategy.md) explains the 65 GB requirement, the test-only bypass, and options for real storage capacity.
- [Upstream landscape](upstream-landscape.md) records relevant upstream projects and what each contributes.
- [Xcode hosting options](xcode-hosting-options.md) compares Xcode Cloud, GitHub-hosted Xcode 27, and Mac-hosted workers, and records the first-run installation limits.
- [Upstream snapshot data](upstream-snapshot-2026-12-18.json) preserves the sampled revisions, branches, releases, issues, and source paths in a structured format.

Research findings guide the next integration steps; they do not substitute for a successful, real Xcode 27 build on the target.
