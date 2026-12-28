# Build recipes

Copyright (c) 2026 Tarek Wasfy. GPL-3.0-or-later.

## Dumpling Dispatch over VPN

Start Network access in MacDroid, pair the client on a private VPN and set
MACDROID_SERVER, MACDROID_TOKEN and MACDROID_CERT_PIN in the local environment.
Never paste the token or pin into a prompt or commit them. Replace example
paths with real paths. The CLI requires Python 3.10+ and a reachable server.

1. Call `check_connection`. Inspect the individual results and selected guest.
2. Call `submit_build` with project `/Projects/DumplingDispatch/Dumpling.xcworkspace`,
   root `/Projects/DumplingDispatch`, scheme `Dumpling`, sdk `iphoneos`.
   The tool uploads the source tree, excluding common secrets and caches.
3. Save the returned local job ID. Poll `get_build_status` until it contains
   `finished` and `exit_code`. Zero means the CLI completed successfully.
4. Call `download_build` with that ID and a new local directory. Inspect
   member names and the SHA-256. A successful unsigned build does not prove
   signing, export or App Store acceptance.

CLI equivalent, from the repository root:

```sh
tools/cli/macdroid --server "$MACDROID_SERVER" upload /Projects/DumplingDispatch/Dumpling.xcworkspace --root /Projects/DumplingDispatch
tools/cli/macdroid --server "$MACDROID_SERVER" schemes REMOTE_JOB
tools/cli/macdroid --server "$MACDROID_SERVER" build REMOTE_JOB --scheme Dumpling --sdk iphoneos
tools/cli/macdroid --server "$MACDROID_SERVER" log REMOTE_JOB
tools/cli/macdroid --server "$MACDROID_SERVER" download REMOTE_JOB
```

If upload fails, check VPN route, pairing and certificate pin. If desktop MCP
works while build fails, read the job log and guest diagnostics before
starting another build. Never restart an active worker without authorization.

## Pretzel Pier via SMB

Mount the owner's share in the guest at /Volumes/PretzelPier. Do not put
passwords in SMB URLs. Copy and edit the example in
`examples/workflows/smb-build.json` so guest paths, scheme and result
directory match the share. DerivedData must stay on guest storage.

```sh
tools/cli/macdroid-workflow validate pretzel.json
tools/cli/macdroid-workflow -s DEVICE run pretzel.json
```

Expect validation success followed by a job report. Verify the result directory
on the share. A Mac host mount does not establish a guest mount. Check guest
network reachability and mount permissions if the share is missing.
