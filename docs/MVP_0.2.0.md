# Gallery Share 0.2.0 — first everyday release

**Status:** Planned. Milestone numbers are targets, not shipped builds. Baseline: `main` at `0bd99b3`.

The [product vision](PRODUCT_VISION.md) defines the user journey. This plan covers feasibility and the first usable MVP in the [roadmap](ROADMAP.md). Store publication is a later milestone.

## What the user should experience

1. **Set up once.** Enter the Nextcloud server, account and app password. Test the connection, map local folders to remote source folders and select a separate sharing root. Keep existing settings across updates.
2. **Select in the gallery.** Share one or more images to Gallery Share. Check automatically and show the selected and verified counts. No routine cloud browsing.
3. **Resolve problems.** For example, show “22 of 25 found” and identify the three missing photos. Explain how to run the usual sync manually. “Check again” keeps the selection while Android permits access. Explain ambiguity, permission loss and network failures separately.
4. **Confirm once.** Suggest an editable share name, show the photo count and explain that anyone with the link can view the copies. Show progress and allow cancellation.
5. **Send one link.** Offer “Share link” through the Android chooser and “Copy link”. The recipient needs no Nextcloud account.
6. **Manage later.** The launcher shows connection status, settings and app-created shares with name, date, photo count, share, copy and removal actions.

## Baseline and design

The prototype receives single and multiple image intents, stores encrypted connection settings and probes multiple remote directories by name and size. `PathSafety` and `SharingReducer` provide starting points. Candidate matches are not proof of identity. Samsung Gallery and managed Nextcloud behavior still need live validation.

Keep the existing Kotlin app. Drive the UI from the production `SharingReducer`, extending it for verification, recovery and cancellation. Keep Android URI access, WebDAV, OCS and protected local persistence behind separate adapters. Persist a minimal account-bound job record before remote changes; reconcile uncertain results against the server before retrying. Never assume a saved URI still grants access.

Apply [architecture invariants S1–S8](ARCHITECTURE.md#invariants) at the provider boundary. Record significant choices through the [ADR workflow](adr/README.md).

## Delivery sequence

Each milestone should produce a reviewable PR with test evidence for its exact commit. Split larger milestones as needed. Do not enable a dependent feature until its prerequisites have been demonstrated.

### 0.1.1 — feasibility with disposable test data

- On a Galaxy S25 Ultra, inspect Samsung Gallery metadata availability, relative directories, single/multiple sends and grant lifetime across app switches.
- On the target managed IONOS Nextcloud, check metadata and available content checksums. In a dedicated test hierarchy, validate folder creation, server-side COPY without overwrite, verification, read-only public folder links, anonymous access, revocation and bounded cleanup.
- Record sanitized capabilities, limitations and before/after source checks. Do not include private paths, links, photos or credentials. Resolve the [identity proposal](adr/0001-photo-identity.md) using this evidence before enabling normal copying.

### 0.1.2 — setup and photo identity ([#6](https://github.com/cip/gallery-share/issues/6))

- Implement the setup flow, including safe password replacement and connection testing. Support several nested folder mappings, for example `DCIM/Camera` → `/Photos/Camera` and `Pictures` → `/Photos/Pictures`, with `/Shares/GalleryShare` as a separate example destination.
- Reject overlapping or unsafe roots. Narrow candidates by mapping, name and size, then verify identity. Test duplicate names, equal-size different files, edits, missing metadata and unsupported providers. Block unresolved selections.

### 0.1.3 — manual sync and recovery ([#7](https://github.com/cip/gallery-share/issues/7))

- Preserve the selection across rotation, switching to FolderSync and process recreation when permissions allow. Request reselection if grants expire.
- Distinguish “not found at configured locations” from an invalid mapping, ambiguous result, offline server or permission failure. Retry checks without uploading or starting sync.

### 0.1.4 — isolated server-side copies ([#8](https://github.com/cip/gallery-share/issues/8))

- Create a unique app-owned folder below the sharing root. Keep display names separate from storage identifiers. Resolve filename collisions without overwriting.
- Copy only verified sources via WebDAV COPY. Never MOVE, upload, rename or modify originals. Recheck the complete destination against the verified selection before publication.
- Exercise cancellation, failure at copy 17 of 25, dropped responses, repeated taps and restart. Resume safely or stop with an actionable error. Never publish a partial set.

### 0.1.5 — one public link ([#9](https://github.com/cip/gallery-share/issues/9))

- Create a read-only public folder link through OCS only after full verification. Reconcile timeouts before attempting another creation.
- Verify anonymous recipient access and Android text sharing. A repeated action must reuse the confirmed link.

### 0.1.6 — management and cleanup ([#9](https://github.com/cip/gallery-share/issues/9))

- Provide the launcher list and explicit removal confirmation. Verify account and link ownership, revoke the link, then verify folder ownership and expected contents before removing disposable copies.
- Stop deletion on unexpected contents, changed ownership or uncertain paths. Report partial cleanup and support safe retry. Never delete the sharing root.

### 0.2.0 — installable everyday build (subset of [#10](https://github.com/cip/gallery-share/issues/10))

- Provide English defaults, German translations, actionable errors, accessible controls, an app icon, installed version information and setup instructions.
- Verify stable APK signing, increasing version codes and in-place updates that preserve settings and share records. Keep store distribution, wider device coverage and publication requirements on the roadmap.

## Acceptance evidence

Report [test results](TESTING.md) separately for deterministic JVM/model scenarios, Android emulator execution, physical Samsung Gallery and live Nextcloud. Record the commit, APK identity, provider/device versions, failures and untested cases. A successful build alone does not close these gates.

Run this checklist with disposable images on the target setup:

- [ ] A new user installs and configures the app without editing code.
- [ ] Select 50 photos across multiple folders in Samsung Gallery and open Gallery Share.
- [ ] Leave some photos unsynced, run FolderSync manually and check again without reselection while grants remain valid.
- [ ] Create one link and send it through a messenger.
- [ ] Compare sender effort with WhatsApp and complete the [birthday party acceptance test](PRODUCT_VISION.md#birthday-party-acceptance-test) with the sender offline. Check both single-photo saving and downloading the full set in the recipient's mobile browser.
- [ ] Open all 50 expected photos, and no others, without signing in.
- [ ] Install an update in place; verify settings and the share remain available.
- [ ] Remove the share and confirm the public link no longer works and only its disposable copies were removed.
- [ ] Compare source paths and contents before and after the entire run. No original changed.
