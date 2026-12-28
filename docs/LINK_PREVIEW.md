# Link sharing preview

See [ADR 0003](adr/0003-test-folder-link-sharing.md) for the safety rules.

## Set up once

1. Open Gallery Share, or tap the gear in its share sheet, and enter your main photo folder, for example `/Photos`. Subfolders are included, so new month folders need no change.
2. Keep the suggested share folder `/GalleryShare` or enter another one outside your photo folders, and save. The password can stay blank if one is already saved. If the folder is missing, the app offers to create it. It adds a short Readme and `.gallery-share.json`, which marks the folder as its own. If an existing folder contains other files, the app asks before using it.
3. The check reports missing folders and whether the server can search subfolders.

Leave the share folder out of your photo sync, and do not share the folder itself.

## Test

1. Select photos from different months in the gallery, share to Gallery Share, check title, duration and languages, and tap **Create link**.
2. When the link is ready, send it with or without text through a messenger. Going back should lead to the gallery.
3. Turn off the sender's phone or its network. Open the link on another device on a different network without signing in. Save one photo and download the full set.
4. Repeat with a photo that is not synced yet. No folder or link should appear. Sync it, then tap **Create link** again.
5. Share a mixed selection with a large video. Confirm that the video plays or downloads on the other device.
6. Confirm the originals are unchanged.
7. Open **My links**, remove the link and reopen it in the browser. It should no longer work. Confirm that only its copies disappeared from the share folder.

Links stay active for the selected time or until removed. Afterwards the copies remain until the entry is removed under **My links**. Check that the Readme is shown above the photos and that the downloaded folder carries the title.

Record the commit, app version, server version and outcome of each step. Leave out links, paths, photos and credentials.

## Videos

Videos work like photos and must be synced to one of the photo folders, see [ADR 0005](adr/0005-videos.md). Copying a large video can take minutes. Keep the app open until the link is ready.

## Photo location

Android hides location data in shared photos from the app, but the size stays the same, so matching works without a location permission. Copies are unchanged originals, so recipients can read any location data in them.
