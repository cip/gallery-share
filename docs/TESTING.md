# Testing strategy

Testing must demonstrate both **what the app does** and **what it is structurally incapable of doing**.

## Model-based behavior

Model the sharing workflow independently of its implementation:

```text
ReceivedSelection
  -> Resolving
     -> Ready | MissingPhotos | AmbiguousPhotos | Failed
MissingPhotos -> Rechecking -> Resolving
Ready -> PreparingShare -> Copying -> Verifying -> Publishing -> Completed
Copying/Verifying/Publishing -> RecoverableFailure -> Retry | Cancel
Completed -> CleanupRequested -> CleanupValidated -> Removed
```

Use a deterministic fake clock/network/storage and a fake provider that records every API operation. Test short virtual sequences, not real-time waits. Sequence tests should cover interruptions, retries, duplicate callbacks, user cancellation, repeated share intents, and partial remote success.

## Safety properties to assert on *every* generated sequence

- No writes, MOVE, deletion, upload, or rename under source roots.
- No operation that writes to an overlapping or unverified destination.
- Only verified copied files are exposed through published shares.
- A missing/ambiguous source does not silently become a guessed file.
- Cleanup never deletes source or unmanaged destination content.
- Retry cannot overwrite unrelated remote files or accidentally republish partial shares.
- Source trees remain byte-for-byte identical in stateful fake-provider snapshots.

Property-based fuzzing: tricky names and path encodings, Unicode and separators, conflicting names, duplicate EXIF data, edited photos, identical names in different folders, mismatched lengths/hashes, provider redirects, and insufficient permissions.

## Tests by layer

- **Domain:** Pure mapping, canonicalization, collision handling, share state transitions, cleanup guards.
- **Data adapters:** WebDAV request method/path assertions (COPY vs MOVE), OCS response parsing, auth failures and interrupted network operations.
- **UI:** share-intent ingestion, multi-selection feedback, human-readable missing-sync guidance, Check again, cancellation, error recovery, accidental delete prevention.
- **Integration:** Against a disposable Nextcloud test instance with separate source and share roots; not against a user's real photos.
- **Device:** Samsung Gallery and at least one additional Android share source; verify URI access without assumed filesystem access.

## CI requirements

Run fast unit/model/property tests on every PR; keep expensive device/integration checks separated and reported by commit. No long physical delays. CI should include Android compile, lint/static checks, relevant tests and release-artifact integrity. Store credentials only as protected secrets; no private gallery content in CI.

## Release gates

A release cannot pass if any safety invariant is violated, tests are flaky in path/mutation code, or an interrupted share can be mistaken for a completed one. A usable flow on a different person's storage arrangement is a requirement, not an enhancement.

Optional future LLM-assisted judgement can review UX transcripts or human-readable error wording, but it must not replace deterministic correctness and safety assertions.
