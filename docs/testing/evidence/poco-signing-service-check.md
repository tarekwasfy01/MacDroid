# Poco signing and service checks

The suggestion that DVTSigningCertificate and xpc_add_bundle implicate
signing or XPC is a useful hypothesis. The earlier frame mapping used addresses
from different runs and is not definitive. A corrupted developer certificate
has not been established.

## Observations

On the Poco guest, the read-only service check returned:

- System and GUI launchd domain queries: exit 141.
- Xcode version query: exit 0.
- Strict verification of both /usr/bin/true and the Xcode xcodebuild executable:
  exit 1, with CSSMERR_TP_NOT_TRUSTED in the detailed check.
- Signing identity query: exit 0, with zero valid identities reported.
- Login keychain settings query: invalid parameters error.
- A temporary process dropped to UID 501 still aborted during scheme discovery
  and a real iOS build with exit 134. Its FSEvents stream also failed.

These results apply to the MacDroid command execution context. They do not
prove that the installed Xcode is corrupted, that a user keychain is locked,
or that any certificate should be removed. No trust settings, keychains,
launchd services, or Xcode files were changed.

## Reproduce

With the MacDroid command bridge available:

```sh
tools/cli/macdroid-service-check -s DEVICE_SERIAL
```

The check reports exit codes only and does not print signing identities or
certificate contents. The system-root-store query can return success without
listing certificates, so its status alone does not establish a healthy store.

Investigate the guest bootstrap and trust services before modifying signing
material. Verify a successful real Xcode build after any runtime correction.
