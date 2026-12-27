# 0001 — Verify photo identity before server-side copying

- Status: Accepted
- Issue: [#6 — Reliable photo identity and FolderSync directory mapping](https://github.com/cip/gallery-share/issues/6)
- Decision date and review: 2026-12-27, maintainer decision for [PR #16](https://github.com/cip/gallery-share/pull/16)
- Supersedes / superseded by: None

## Context

Publishing the wrong image would disclose private content. The first link preview downloaded every cloud photo to compare SHA-256. That worked on the target server, but a party selection of 50 photos would transfer about 450 MB. This defeats sharing with less effort than a messenger. Photos are already synced to a known folder under their original names.

## Decision

Match by filename in the configured folder and exact byte size, using metadata only. Require exactly one match per photo. Never download or upload photos to share them.

Pin the observed version with its ETag through `If-Match` on COPY. Check names and sizes of the complete copy before publication. Stop on a missing file, a different size, duplicate names or a missing ETag.

## Alternatives

- Name alone would miss edits and incomplete uploads. Size costs nothing extra.
- Comparing complete contents is stronger but transfers the entire selection. It remains available as an optional diagnostic.
- Server checksums need no download, but availability depends on the upload client.

## Consequences

Two different photos with the same name and byte size in the mapped folder cannot be told apart. The maintainer accepts this risk. Camera names contain the capture time, and edits normally change the size. Reconsider this for sources with generic names, and treat matches in more than one mapped folder as ambiguous.

Matching works on size, so it does not need access to photo location data.

## Verification

Tests cover missing files, different sizes, duplicate names, source changes before COPY and that photos are never downloaded. The optional content comparison can check doubtful cases.
