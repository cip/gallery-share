# 0002 — Preserve the local preview signing identity and settings

- Status: Superseded
- Issue: [#10 — Versioning and release CI](https://github.com/cip/gallery-share/issues/10)
- Decision date and review: Pending
- Supersedes / superseded by: Superseded by [ADR 0004](0004-build-variants-and-signing.md)

## Context

The installed debug and PR #14 CI APKs had different signing certificates. The separately installed local preview has its own encrypted configuration. Uninstalling it destroys local state.

## Decision

Keep the existing preview package, local signer, preferences format and Android Keystore alias across updates. Pin a private copy of the matching local debug key outside the checkout. Serialize local builds and reserve increasing codes before building. Verify the installed and candidate APK identities, then compare the encrypted settings before and after replacement and test decryption on device.

## Alternatives

Changing the application ID isolates data. Signing with a new key cannot update the installed preview. Sharing a developer debug key with CI would expose unrelated debug builds. CI needs a separate protected signing design.

## Consequences

This update path is limited to one local builder and a configured preview. Protect the private Termux state. Loss of the key, uninstalling or clearing app data cannot be repaired by the updater. No migration from another package or automatic rollback is attempted.

## Verification

Test concurrent reservations, counter loss or exhaustion, package and signer mismatches, and settings readability after a physical update. Revisit before distributing a stable CI or store build.
