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
6. Open **My links**, remove the link and reopen it in the browser. It should no longer work. Confirm that only its copies disappeared from the share folder.

Links stay active until removed or expired by the server.

Record the commit, app version, server version and outcome of each step. Leave out links, paths, photos and credentials.

## Photo location

Android removes location data from shared photos unless the app holds `ACCESS_MEDIA_LOCATION`. The size stays the same, so creating a link does not need this permission. Only the optional checks under Details and settings ask for it, because they compare contents. On Android 17, a synthetic geotagged MediaStore photo with a temporary read grant returned changed bytes without the permission and exact bytes with it. `MediaStore.setRequireOriginal` failed for such a grant and is not used.

Copies are unchanged originals, so recipients can read any location data in them.

`OriginalPhotoTest` repeats this check on a device. Pass `photo` (MediaStore URI of a synthetic geotagged photo owned by another app) and `sha256` as instrumentation arguments. Without them it is skipped.
