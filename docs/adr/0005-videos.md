# 0005 — Share videos like photos

- Status: Accepted
- Issue: None, requested by the maintainer on 2026-12-28
- Decision date and review: 2026-12-28, maintainer decision for [PR #26](https://github.com/cip/gallery-share/pull/26)
- Supersedes / superseded by: None. Extends [ADR 0001](0001-photo-identity.md) and [ADR 0003](0003-test-folder-link-sharing.md) to videos

## Context

People select photos and videos of an event together. Galleries then send one mixed selection, usually with the type `*/*`. Videos can be several gigabytes, so a server may need minutes for one copy.

## Decision

Videos follow the same rules as photos: match by filename and exact size, pin the ETag on COPY, verify names and sizes before publication. They are never uploaded or downloaded. They must be synced to one of the configured photo folders.

For a wildcard type, the app asks the content provider for the type of every file. If any file is neither a photo nor a video, or its type is unknown, nothing is shared. Leaving files out silently would create an incomplete share.

COPY may take up to 15 minutes. All other requests keep their shorter limits. A lost answer is handled as before: the next attempt reads the folder first, and a folder with a wrong size is never published.

Filename extensions decide only the wording for recipients and which file is used as preview.

## Alternatives

- A separate folder setting for videos adds setup work. Photo folders already accept several entries.
- Converting or shrinking videos would need a download and an upload.

## Consequences

Copies of videos use as much space in Nextcloud as the originals. A proxy in front of the server can still end a long COPY early. The user can then try again. If the server is still copying at that moment, the attempt may fail or start a new folder, and the abandoned one stays listed for removal.

Whether recipients can play a video in the browser depends on its format. They can always download it. Previews in My links need video support on the server.

## Verification

JVM tests cover mixed selections, a copy that takes 10 minutes, a partly copied video and unchanged originals. Emulator tests resolve the share intents and read types from the real MediaStore. Still open: a mixed selection from Samsung Gallery and a large video on the managed server.
