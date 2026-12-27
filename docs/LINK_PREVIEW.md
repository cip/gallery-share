# Link sharing preview

Available only in the local preview build. See [ADR 0003](adr/0003-test-folder-link-sharing.md) for the safety rules.

## Set up once

1. In Nextcloud, create two separate folders, for example `/GalleryShareTest/Photos` and `/GalleryShareTest/Shares`.
2. Put copies of a few disposable gallery photos in the first folder. Keep the filenames and original quality.
3. In Gallery Share, enter both folders in Nextcloud settings and save. The password can stay blank if one is already saved.

## Test

1. Select the same photos in the gallery, share to Gallery Share and tap **Create link**.
2. Android's share sheet opens when the link is ready. Send the link through a messenger.
3. Turn off the sender's phone or its network. Open the link on another device on a different network without signing in. Save one photo and download the full set.
4. Repeat with a photo missing from the test folder. No folder or link should appear. Add it, then tap **Create link** again.
5. Confirm the test photos in the first folder are unchanged.

Links stay active until removed or expired by the server. Remove test shares and copies in Nextcloud. The app cannot remove them yet.

Record the commit, app version, server version and outcome of each step. Leave out links, paths, photos and credentials.

## Known uncertainty

Android may remove location data from photos before another app reads them. Those bytes then differ from the synced original at the same size, and the app reports a different version. Test photos with and without location data before changing the identity check or requesting another permission.
