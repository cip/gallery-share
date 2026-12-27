# 0001 — Verify photo identity before server-side copying

- Status: Proposed
- Issue: [#6 — Reliable photo identity and FolderSync directory mapping](https://github.com/cip/gallery-share/issues/6)
- Decision date and review: Pending
- Supersedes / superseded by: None

## Context

Gallery Share can compare filenames and byte counts. Different photos can have both in common. Publishing the wrong image would disclose private content. Samsung Gallery's available metadata and the target Nextcloud server's checksum support have not yet been established.

## Decision

Use configured mappings, name and size to narrow the search. Prefer comparing a locally computed SHA-256 digest of the selected content with a trustworthy SHA-256 checksum for the current remote file. Require exactly one verified candidate. Do not treat an ETag as a content digest.

Only verified sources may reach the copy adapter. Bind verification to the source version and verify the resulting copy before publication. If the required evidence is unavailable, stale or ambiguous, stop and explain the problem. Keep normal copying disabled until the verification strategy has been validated.

Android strips location data from shared photos unless the app holds `ACCESS_MEDIA_LOCATION`. Three real gallery selections failed for this reason, and a [device check](../LINK_PREVIEW.md#photo-location) confirmed it. Request the permission instead of relaxing the comparison.

## Alternatives

- Name and size alone are inexpensive but cannot distinguish equal-size edits.
- Downloading remote candidates for byte comparison may work without server checksums but can transfer the entire selection. Assess bandwidth and privacy before adopting it.

## Consequences

Local hashing costs time and requires readable URI grants. Transformed gallery exports may differ from synced originals. Servers lacking suitable checksums may require a different approach. Existing candidate results must be rechecked before they can authorize a copy.

## Verification

Use disposable files to test equal names and sizes with different content, missing checksums, duplicate matches, expired permissions and source changes between verification and COPY. Confirm checksum semantics and version handling on the managed server, and compare gallery-provided bytes with synced originals on the device. Revisit this proposal if the normal Samsung Gallery workflow cannot be verified reliably.
