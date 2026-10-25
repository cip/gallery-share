# First read-only Nextcloud connectivity slice

The initial adapter performs only HTTPS **HEAD** requests against Nextcloud's DAV files endpoint. It never uploads, copies, moves, modifies, shares, or deletes anything. It uses Basic authentication with an app password in memory for the request. Credentials must never be logged. This is **not** the final secure credential onboarding flow.

A selected Android content URI can provide a display name via ContentResolver, but a filename alone **does not prove which Nextcloud image it is**. A matching remote path must be constructed from an explicitly configured path mapping. HEAD confirms presence, not image identity. Before enabling copying/sharing we need unambiguous mapping and, where practical, size/hash/metadata validation and duplicate handling.

Initial prototype limitations: no persistent credential store, no automatic directory mappings, no real multi-photo identity resolution, no background work, no automatic FolderSync trigger. The networking adapter is intentionally not wired to the share UI until safe setup and mapping exist. It is independently unit-tested using a fake HTTP transport.

## Next milestone
Build a minimal credentials/setup screen backed by Android Keystore-protected storage and a read-only 'Check connection' action. Then add per-photo source mapping and missing/ambiguous reporting, validated on a Samsung device and disposable Nextcloud test data.
