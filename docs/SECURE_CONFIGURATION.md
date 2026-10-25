# Secure configuration and read-only candidate checks

The launcher Settings screen stores the Nextcloud URL, username, app password, and a remote source directory. Values are encrypted using Android Keystore AES-GCM with an app-private nonce/ciphertext blob. Android backup is disabled to avoid restored ciphertext without its original key. 'Forget configuration' clears stored values. Use a dedicated Nextcloud app password rather than the main account password.

The gallery Share activity exposes **Check selected photos**. For each received content URI it reads the display filename using ContentResolver, constructs a candidate path within the configured source directory, then issues a read-only HEAD request.

**Critical correctness limit:** A filename and HTTP 2xx do not prove that the cloud file is the selected image. The app explicitly displays 'candidate exists (identity not verified)'. No copy or public sharing action may be enabled based on this weak match. Real identity resolution (mapping, duplicate detection and independent verification) is the next milestone.

The source directory currently assumes a flat mapping. Nested directories and FolderSync-specific renaming are not supported. The check does not synchronize anything and cannot modify cloud files. Never infer a source root merely from the local content URI.

The UI is a prototype, not yet a polished or store-ready onboarding experience. In particular, the in-memory plaintext value shown in the password field is needed for this initial design but should be replaced by a credential-preserving edit flow that does not reveal stored credentials on subsequent opens. Treat screenshots of settings as sensitive.
