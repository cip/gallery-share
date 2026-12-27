# Gallery Share

**Select photos in the gallery you already love. Share them through your own cloud in a few taps. Never move or endanger the originals.**

Gallery Share is a planned open-source Android utility for sharing a selection of existing photos via a single link, without navigating a cumbersome cloud file manager or manually moving/copying photos into share folders.

> **The problem we solve:** Photos are already organized in the phone's gallery and backed up to a cloud store. Someone asks for the pictures from a birthday or trip. Sharing them should take seconds, not an expedition through folders, ambiguous "move"/"copy" controls, and cleanup that could accidentally delete the originals.

## Product promise

1. Select multiple photos in **Samsung Gallery or another Android gallery**.
2. Tap Android **Share** and choose Gallery Share.
3. Gallery Share **locates the matching, already-synced photos** in the configured cloud storage, without uploading anything.
4. If some files are not synced yet, it clearly identifies them and asks the user to run **FolderSync** (or their existing sync solution). Then tap **Check again**. No automatic sync in the MVP.
5. It **copies** the available source files server-side into a separately configured sharing root, creates **one public link** for the resulting folder, and opens the normal Android share sheet to send that link.
6. A share can later be removed, including its disposable copies. **The original photo hierarchy is never modified.**

The product is **not a new photo gallery**, automatic backup service, or replacement for FolderSync. It should make sharing photos dramatically easier while letting existing gallery, sync, and storage tools do their jobs.

## Why this exists

Typical cloud file sharing starts from the storage provider's UI. People start from their **photos**. Finding the same images again in a cloud UI, collecting them into an unrelated folder, and choosing between copy and move are unnecessary steps with real data-loss risks. The current workaround is so much more difficult than sending pictures through a messenger that users avoid their own cloud altogether.

We are building the missing bridge between **Android's gallery share action** and **link-based sharing from self-hosted or managed storage**.

## MVP scope

- Android share target for multiple images (Android `ACTION_SEND_MULTIPLE`; also consider `ACTION_SEND`).
- Minimal onboarding for a Nextcloud server, credentials, source path mapping(s), and an independent sharing root.
- Read-only matching of selected local images to existing cloud originals; no guesses that silently select the wrong file.
- Clear missing/ambiguous-file feedback, manual sync guidance, and retry without losing selection.
- Server-side **COPY** from source hierarchy to a newly created share folder within the sharing root.
- One public link to that folder, delivered via Android Sharesheet.
- Safe cleanup of disposable share folders (separately confirmed).
- Actionable errors, progress, cancellation, and recovery for partial failures.
- Tests focused on safety, matching correctness, and real Android share flows.

## Out of scope for the MVP

- Building another photo timeline, browser, editor, or photo organizer.
- Uploading photos, implementing a second sync engine, or automatically launching FolderSync.
- Modifying, moving, renaming, or deleting source originals.
- A hosted backend, Nextcloud server plugin, public virtual album viewer, or cross-provider storage implementation.
- Prematurely complex user/account provisioning.

## Architecture in one glance

```text
Android Gallery -- Android Share Intent --> Gallery Share
                                          |
                                          | read metadata / source mapping
                                          v
                                   Nextcloud via HTTPS
                                          |
               source photo tree (read-only by policy)
                                          |
                                          | server-side COPY (never MOVE)
                                          v
                 separate disposable sharing root (writes allowed)
                                          |
                                          v
                          public folder link --> Android Sharesheet

FolderSync Pro (existing nightly/manual job) --> source photo tree
```

**Source root and sharing root must be disjoint**. Their paths are configurable, and destructive operations are strictly confined to app-managed share folders under the sharing root. We must never modify the source tree, including when requests fail, are retried, or the sharing root is cleaned.

Nextcloud is the **initial storage adapter**, not the product's identity. Prefer clean interfaces so that other providers can be added later without redesigning the gallery-facing UX.

See [Product vision](docs/PRODUCT_VISION.md), [Architecture and security](docs/ARCHITECTURE.md), [MVP and release roadmap](docs/ROADMAP.md), and [Testing strategy](docs/TESTING.md).

## Design and contribution principles

- **Solve the real task:** From selected images to one shareable link with as few deliberate steps as possible.
- **Keep existing tools:** The gallery is the UI for selecting photos; FolderSync owns synchronization.
- **Protect the originals by construction**, not merely with warning dialogs.
- **No silent uploads or surprise background synchronization.**
- **Be friendly to nontechnical users:** Setup may require a few details once; everyday sharing must not.
- **Ship a real Android app early:** Develop toward Play Store readiness, rather than a bespoke personal script.
- **Open source:** Documentation, UX, tests, and setup must work for people who do not share the original developer's phone, storage layout, or cloud provider.
- **Avoid premature features:** If a change doesn't improve safe and simple sharing, challenge its priority.

## Status

The Android prototype accepts shared images and checks Nextcloud candidates by name and size. Its [read-only diagnostic](docs/NEXTCLOUD_READONLY.md) reports gallery metadata availability and compares SHA-256 when provided. The local preview can also [create a link from test folders](docs/LINK_PREVIEW.md). Other builds do not copy or publish photos. See the [0.2.0 implementation plan](docs/MVP_0.2.0.md) for milestones and real-device acceptance criteria.

## Development

See [AGENTS.md](AGENTS.md) for implementation rules and the [architecture decision records](docs/adr/README.md) for decisions and their review workflow.

## License

A license has not been chosen yet. Before public distribution or accepting external contributions, choose and add an OSI-approved license (for example Apache-2.0). Do not assume the repository is already licensed for reuse.
