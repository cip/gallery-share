# Architecture and security

## System boundaries

- **Android Gallery** owns photo selection.
- **FolderSync or another existing tool** owns upload/synchronization of originals.
- **Gallery Share** receives selected image URIs, identifies existing cloud originals, copies them server-side to a separate disposable root, and makes public links.
- **Nextcloud Managed** stores files and exposes WebDAV/OCS APIs. No custom PHP, plugin, or server lifecycle management is required.
- Optional NAS replication remains external and is not in MVP scope.

## Example layout (configurable, not hard-coded)

```text
Nextcloud account:
  /Backup/Phone/Camera/...      # SOURCE root (read-only policy)
  /Shares/GalleryShare/...      # DESTINATION root (app-managed disposable copies)
```

Source and destination may be elsewhere in the hierarchy, but neither may contain the other. More than one source mapping may be configured. Store normalized canonical paths; reject parent traversal, malicious percent-encodings, slash confusion, alternate Unicode normalization, and symlink/redirect/alias surprises where detectable. Server-side permissions are preferable as a second line of defense.

## Proposed Android design

Follow Android-recommended **Clean Architecture** layering:
- **UI/presentation:** Share Intent entry, setup, matching status, retry, copy/share progress, share management.
- **Domain:** SelectedPhoto, SourceMapping, CloudFile, MatchResult (found/missing/ambiguous), SharePlan, ShareJob; use cases for match, validate, prepare, publish, cleanup.
- **Data/providers:** Android ContentResolver media metadata, credential storage, Nextcloud WebDAV/OCS adapter, provider-neutral interfaces.
- Use dependency inversion and test fakes. Avoid network calls or mutating actions in composables/viewmodels without domain operations.

Use Android-provided content URIs; do not assume direct filesystem paths or persistent URI grants. Where gallery metadata is insufficient, ask users to resolve ambiguity instead of inventing matches.

## Share workflow (intended)

1. Receive `ACTION_SEND_MULTIPLE` (or `ACTION_SEND`) with image and video content URIs.
2. Validate count and MIME types; prepare a selected-photo session with stable identity while URI permission is available.
3. Resolve expected cloud files from configured FolderSync-like path mapping plus available metadata.
4. Verify remote existence and identity conservatively. Distinguish found / missing / ambiguous / inaccessible.
5. For missing files: show guidance to run the existing sync tool; recheck on user command; **never upload**.
6. Confirm a separate destination under the sharing root; reject nested/overlapping roots and unsafe paths.
7. Create unique app-managed share folder and COPY only verified source files into it over WebDAV; **no MOVE**.
8. Verify complete contents; only then create a public share via OCS and expose its URL.
9. Invoke Android Sharesheet to send the link.
10. Later allow explicit deletion of the share link and only its app-managed folder. Maintain enough bookkeeping to avoid deleting external content.

### Permissions and credentials

MVP may authenticate as the user's Nextcloud account, so **client-side policy alone is not server-side least privilege**. Clearly disclose this limitation. Prefer provider-supported scoped credentials or a dedicated account with read-only access to source and write access only to destination as an optional later hardening path; verify feasibility with managed providers. Never claim app-internal restrictions make full-account tokens harmless.

Do not log passwords, tokens, private URLs or photo contents. Prefer a dedicated app password/token if supported; store using Android security best practices and support revocation. Use TLS validation. Do not expose privileged credentials in public share pages.

Public link creation changes Nextcloud metadata even when source files are immutable. Cleanup is destructive **only within the explicitly designated disposable share hierarchy**.

### Invariants

**S1** All write-like WebDAV operations have destination paths strictly below the configured sharing root.
**S2** No write, delete, rename, MOVE, or overwrite request targets a source root.
**S3** Copy operations originate in verified source files and target app-owned unique destination names only.
**S4** Cleanup only deletes folders demonstrably created by this application, never the sharing root itself.
**S5** A public link is produced only for a complete and verified share, not for partial copies.
**S6** Retries remain idempotent or detect collisions; no duplicate overwrite of unrelated files.
**S7** No upload of photos, videos or automatic FolderSync trigger in MVP.
**S8** Uncertain mappings yield explicit ambiguity/missing results rather than silent substitution.

All invariants should be enforced in the repository/adapter boundary, not only UI controls. Prefer allowlisted operations and safe path types over scattered string-based checks.

### Feasibility to validate early

- Android intent URI lifetime and reliable extraction of metadata on Samsung Gallery/other galleries.
- Nextcloud managed-instance WebDAV COPY, PROPFIND, MKCOL, DELETE scoped to destination, and OCS public share creation.
- Whether server-side COPY is allowed from source to destination with chosen account permissions.
- Preview/metadata performance at scale.
- Error handling on interrupted COPY or mismatched account rights.

No API integration has been verified against the target IONOS instance yet; this document describes the design, not an implemented or proven capability.
