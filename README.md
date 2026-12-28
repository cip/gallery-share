# Gallery Share

**Select photos and videos in the gallery you already use. Send them as one link from your own Nextcloud. Your originals are never changed.**

Your photos are already in your phone's gallery and synced to Nextcloud. When someone asks for the pictures from a birthday, you should not have to find them again in a file manager, choose between copy and move, and clean up later. Gallery Share connects the Android share button with a public Nextcloud link.

It is not another gallery, backup or sync app. Your photos must already reach Nextcloud, for example with FolderSync or the Nextcloud app.

## How it works

1. Select up to 100 photos and videos in your gallery and share them to Gallery Share.
2. Check the title, how long the link stays online and the languages for the recipients.
3. Tap **Create link**. The app finds the files in Nextcloud by name and size, and Nextcloud copies them into a separate folder. Photos and videos are neither uploaded nor downloaded.
4. Send the link, with or without a short text. Recipients need no account and no app.

If a file is not in Nextcloud yet, the app names it and creates no link. Run your usual sync and try again.

Opening the app itself shows **My links**: send or copy a link again, or remove one or several at once. Removing turns the link off and deletes its copies. The gear leads to the Nextcloud settings.

## Install and set up

You need Android 8 or newer and a Nextcloud account that is allowed to create public links.

1. Download the APK from the [latest release](https://github.com/cip/gallery-share/releases/latest) and open it on your phone. There is no store version yet, so Android asks for permission to install it.
2. Open Gallery Share and tap **Set up Nextcloud**.
3. Enter the address, your username and an app password. You create one in Nextcloud under Personal settings, Security.
4. Enter your photo folder, for example `/Photos`. Subfolders are included. Enter several folders on separate lines.
5. Keep the suggested share folder or enter another one outside your photo folders, then save. The app checks everything and offers to create the folder.

Leave the share folder out of your photo sync, otherwise the copies can appear in your gallery.

## Safety and privacy

- The app only reads your photo folders. Copies go into the share folder only, and the app never moves files.
- A link is offered only after all copies are complete and the link opens without signing in.
- When removing a link, the app deletes only folders it created itself, and only if they contain nothing unexpected.
- **Anyone with the link can see and download the files.** They are unchanged originals, including location data if present.
- After a link expires, the copies stay in Nextcloud until you remove the entry.
- The app connects only to the Nextcloud address you enter. It has no ads, analytics or tracking.
- Settings are encrypted on the phone and excluded from Android backups. The app password itself gives access to your whole Nextcloud account. You can revoke it in Nextcloud at any time.

[Architecture and security](docs/ARCHITECTURE.md) describes the rules in detail.

## Current limits

- Only Nextcloud is supported.
- Two different files with the same name and exact size cannot be told apart. If a match is found in more than one place, the app stops and shows the paths.
- The app is in English and German. Text for recipients is available in German, Spanish and English.

See the [roadmap](docs/ROADMAP.md) for what is still missing before a store release.

## Development

- [AGENTS.md](AGENTS.md): rules for contributors and coding agents
- [Product vision](docs/PRODUCT_VISION.md): what the app is for, and what it is not
- [Build and CI](docs/BUILD_AND_CI.md), [Testing](docs/TESTING.md)
- [Architecture decision records](docs/adr/README.md)

Please report problems as [issues](https://github.com/cip/gallery-share/issues), without real photos, links, server addresses or passwords.

## License

Gallery Share is licensed under the [Apache License 2.0](LICENSE). The libraries it contains are listed in [THIRD_PARTY_LICENSES.txt](THIRD_PARTY_LICENSES.txt). Both are also shown in the app settings under **Licenses**.

This is an independent project. It is not affiliated with Nextcloud GmbH.
