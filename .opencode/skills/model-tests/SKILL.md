---
name: model-tests
description: Maintain behavioral models, generated event sequences, and safety invariants for gallery share and Nextcloud.
---
# Model-based testing

Model real **component behavior**, not a collection of hand-picked happy-path scenarios.

## Components
- Android share sender / ContentResolver URI grant lifecycle: single/multiple, duplicate, revoked, edited, transient URI.
- FolderSync external upload: absent, pending, complete, delayed, conflicting; Gallery Share never triggers upload.
- Cloud provider: PROPFIND success/not found/ambiguous, permissions/timeout, MKCOL, COPY partial/success, verify, OCS link create, DELETE only disposable objects.
- Sharing reducer: Received → Resolve → Missing/Ready → Copy → Verify → Publish → Share → Optional cleanup.

## Test levels
- Pure domain state transition tests, including generated reproducible sequences with fixed seeds.
- Stateful fake Nextcloud implementing a **reference contract** with source snapshot, destinations, copy side effects, and failure injection. It must model real provider operations, not hardcode expected results for each test.
- Component integration tests ensure production reducer and adapters cooperate. Scenarios must exercise production code, not a second toy orchestration.
- Android emulator tests validate actual intent/URI handling and lifecycle.
- Disposable real Nextcloud adapter contract tests only with synthetic files and explicit opt-in test credentials.

## Invariants
Never write, MOVE, overwrite, upload or delete originals; only COPY from verified source into app-owned share hierarchy. Never publish incomplete share; never delete arbitrary destination. Enforce paths in adapter as well as domain; test retries, concurrent calls, server partial success, and malicious paths.

## Test performance and diagnostics
Virtual clock, fake transport, deterministic seed, bounded operation count. On failure report seed and shortest reproducible sequence where feasible. Separate unit/model from emulator/real Nextcloud checks. Keep reports tied to exact commit/build.
