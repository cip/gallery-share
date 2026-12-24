# MVP and release roadmap

See the [0.2.0 implementation plan](MVP_0.2.0.md) for the delivery sequence and acceptance checklist for phases 0 and 1.

## North star

**From photos selected in the user's existing Android gallery to one cloud link, with no manual file browsing and no risk to originals.**

Ship the smallest real solution, not a new gallery platform.

## Phase 0 — Feasibility spike

- Establish skeleton Android project, reproducible build, basic CI, static analysis, and unit tests.
- Register as Android image share target; measure what metadata/URIs the gallery actually supplies.
- Confirm managed Nextcloud WebDAV reads, safe server-side COPY into an isolated destination, and public-folder share creation.
- Define source path mapping and ambiguity behavior.
- Prove source isolation in tests before enabling mutations.
- Document findings and unexpected limits rather than implying the integration already works.

**Exit:** End-to-end proof on test data without touching originals.

## Phase 1 — First genuinely usable MVP

- Simple connection/onboarding and source/share-root configuration with overlap checks.
- Receive selected photos from an existing gallery.
- Resolve unambiguous already-synced cloud files.
- Missing photos view: manual FolderSync guidance and Check again.
- Copy to disposable share folder, verify completion, create a single public link.
- Share URL through Android chooser.
- Safe errors, retries and share deletion.
- Plain-English UX; no developer-only setup steps for routine use.

**Exit:** Another user can set up their own instance and share photos without reading source code.

## Phase 2 — Store-ready quality

- Documented onboarding, in-app help, clear permissions, privacy policy, icon/screenshots, accessibility, localization support.
- Android background lifecycle robustness, interrupted operation recovery, secure credentials.
- Real-device tests across supported Android versions, gallery providers, and Nextcloud configurations.
- Crash/telemetry decisions (privacy-first, opt-in if needed), compatibility matrix, troubleshooting.
- Versioned releases, signed reproducible release workflow, release notes, support/feedback path.
- Choose and add an OSI-approved license before public reuse/distribution.
- Play Store compliance and publication checks; consider F-Droid packaging.

**Exit:** Public release candidate that is useful beyond its author.

## Later, only if evidence warrants it

- Optional FolderSync trigger (never auto-upload originals).
- More cloud storage adapters via provider interfaces.
- Scoped/dedicated Nextcloud account hardening.
- Links with password/expiration and other share-management options.
- Better duplicate and edited-image identification.
- Optimized bulk matching or caching.

## Explicit no-go scope

Do not add an in-app gallery, cloud sync engine, NAS backup management, server middleware, or virtual album service unless validated user needs require a change of product direction.

## Acceptance tests from the user's problem

1. Photos backed up overnight: choose them in Samsung Gallery, share via one link without navigating Nextcloud folders.
2. Photos taken today before nightly sync: show precisely which are missing; after manual FolderSync run, retry without reselecting.
3. Multiple folders/days: all selected files end in one share folder.
4. A copy failure: never fall back to MOVE, never publish partial share as successful.
5. Delete a disposable share: original photos stay where they were and are still accessible.
6. Overlapping source/share roots, path traversal, ambiguous filenames: fail safely.
7. A new user configures a different Nextcloud layout without source-code changes.
