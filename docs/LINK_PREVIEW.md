# Link sharing preview

Available only in the local preview build. See [ADR 0003](adr/0003-test-folder-link-sharing.md) for the safety rules.

## Set up once

1. In Gallery Share, open Nextcloud settings and enter your main photo folder, for example `/Photos`. Subfolders are included, so new month folders need no change.
2. Keep the suggested share folder `/GalleryShare` or enter another one outside your photo folders, and save. The password can stay blank if one is already saved. If the folder is missing, the app offers to create it. It adds a short Readme and `.gallery-share.json`, which marks the folder as its own. If an existing folder contains other files, the app asks before using it.
3. The check reports missing folders and whether the server can search subfolders.

Leave the share folder out of your photo sync, and do not share the folder itself.

## Test

1. Select photos from different months in the gallery, share to Gallery Share and tap **Create link**.
2. Android's share sheet opens when the link is ready. Send the link through a messenger.
3. Turn off the sender's phone or its network. Open the link on another device on a different network without signing in. Save one photo and download the full set.
4. Repeat with a photo that is not synced yet. No folder or link should appear. Sync it, then tap **Create link** again.
5. Confirm the original photos are unchanged.
6. Open **My links**, remove the link and reopen it in the browser. It should no longer work. Confirm that only its copies disappeared from the share folder.

Links stay active until removed or expired by the server.

Record the commit, app version, server version and outcome of each step. Leave out links, paths, photos and credentials.

## Photo location

Android removes location data from shared photos unless the app holds `ACCESS_MEDIA_LOCATION`. The size stays the same, so creating a link does not need this permission. Only the optional checks under Details and settings ask for it, because they compare contents. On Android 17, a synthetic geotagged MediaStore photo with a temporary read grant returned changed bytes without the permission and exact bytes with it. `MediaStore.setRequireOriginal` failed for such a grant and is not used.

Copies are unchanged originals, so recipients can read any location data in them.

`OriginalPhotoTest` repeats this check on a device. Pass `photo` (MediaStore URI of a synthetic geotagged photo owned by another app) and `sha256` as instrumentation arguments. Without them it is skipped.
