# Read-only feasibility checks (0.1.1)

Use disposable images and a dedicated test account. Save the HTTPS server, user, app password and remote source folders (one per line) in Settings. The connection is stored using Android Keystore. Without saved settings only local checks run.

1. Send one disposable photo from Samsung Gallery, then repeat with multiple photos. Tap **Check selected photos** and open **Details and settings** for diagnostics. Record counts for name, size, relative folder (Android 10+ if exposed) and readable bytes. The app streams up to 128 MiB per photo for SHA-256. A cloud-backed gallery may fetch the original when opened.
2. Switch to another app, return and tap **Check again**. Repeat after rotation. Note any loss of selection or access. Repeat with another sender.
3. Use the existing sync workflow to provide a matching file, an equal-length edit and duplicate names in distinct test folders. Repeat with a missing file. The app checks names and lengths with HTTPS HEAD. For a single candidate after size filtering it requests `oc:checksums` via depth-zero PROPFIND. The local digest and photo bytes stay on the device. Filenames are part of authenticated DAV requests.
4. Record only counts and outcome categories: agrees, differs, other checksums only, absent or failed. A failed request or unrecognized response does not imply missing checksum support. Check the managed server version and upload method; checksum availability may differ by file.

Report the commit, APK version, Android, gallery and server versions with sanitized outcomes. Exclude paths, filenames, hashes, photos, links, credentials and raw logs.

## Optional content comparison

For disposable photos, tap **Compare photo contents** and confirm **Download and compare**. This separate experiment works even when the server does not advertise SHA-256. It repeats HEAD for all configured folders, then streams every equal-size candidate via HTTPS GET into a local SHA-256 calculation. It reserves up to 64 MiB of photo payload across the selection per confirmed run, including duplicate candidates. Metadata, protocol overhead and any local gallery downloads are separate. No disk cache, automatic download on metadata failure, or cloud writes are enabled.

Try a missing file, then sync it externally and compare again. Try a same-name, equal-size edit in another configured folder, then an identical duplicate. Expect one match only for the edit case and ambiguity for identical duplicates. Missing lengths, partial reads, failed requests or cancellation prevent a positive result for that comparison. Cancel closes an active GET; pending gallery or HEAD reads may finish first. A match describes the observed bytes only. No source version is pinned and this check cannot authorize a copy. The separate [link preview](LINK_PREVIEW.md) performs its own verification.

This is diagnostic evidence for [ADR 0001](adr/0001-photo-identity.md), not a verification decision. No source version is bound to the observation. The separate [disposable server tests](MVP_0.2.0.md#011--feasibility-with-disposable-test-data) for COPY, publication, revocation, cleanup and before/after source integrity remain pending.
