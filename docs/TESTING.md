# Testing

Tests must show what the app does and what it can never do. Report the levels separately: a successful build is not an emulator test, and an emulator is not a real gallery or server.

## Automatic tests

| Level | Covers | Runs |
| --- | --- | --- |
| JVM | Rules, texts, matching, publishing and removal against a stateful Nextcloud model | every pull request |
| Emulator | Share intents, real MediaStore entries, encrypted storage, main screen and selection | every pull request |
| Physical phone | Samsung Gallery, installation and update | by hand |
| Real Nextcloud | Permissions, public access, large videos | by hand |

The Nextcloud model in `LinkPublisherTest` checks the [invariants](ARCHITECTURE.md#invariants) on every request it receives. Seeded sequences lose requests and responses and return server errors while sharing and removing. Afterwards the originals must be unchanged, no incomplete set may be public and every removal must be repeatable. A failure reports its seed.

Tests use no real waiting time and no private photos, servers or passwords. Instrumentation tests run only against the Test variant, because they clear its data. See [Build and CI](BUILD_AND_CI.md) for commands.

## Checks on a real phone and server

Use test photos. Record commit, app version, server version and the result of each step, without links, paths, photos or passwords.

1. **Set up** a fresh installation. Try a wrong password and a misspelled folder. Each message should name the cause.
2. **Share** photos from different months in Samsung Gallery and create a link. After sending, the gallery should appear again.
3. **Open the link** on another device in another network, with the sender's phone turned off. Save one photo and download everything. The Readme should appear above the files.
4. **Share a photo that is not synced yet.** No folder or link should appear. Sync it and try again without a new selection.
5. **Share a mixed selection** with a large video. It should play or download on the other device.
6. **Share 50 photos** and count them on the other device.
7. **Remove** one link, then several at once. The links should stop working, and only their copies should disappear.
8. **Update** the app in place. Settings and links should remain.
9. **Compare the originals** before and after. Names, sizes and dates should be unchanged.

## Still open

- A mixed selection from Samsung Gallery and a large video on the managed server
- Another gallery app, other phones and other Nextcloud servers
- The [birthday party acceptance test](PRODUCT_VISION.md#birthday-party-acceptance-test) with someone who does not know Nextcloud
