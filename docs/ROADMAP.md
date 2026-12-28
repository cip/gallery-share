# Roadmap

The goal stays the same: from photos selected in the existing gallery to one link, without browsing the cloud and without risk to originals. See the [product vision](PRODUCT_VISION.md).

## Works today

- Sharing photos, videos and mixed selections from the gallery
- Matching in all subfolders, with a clear message for missing or ambiguous files
- Server-side copies, one verified public link, title, end date and text in several languages
- Sending, copying and removing links, also several at once
- Guided setup with a check of address, sign-in and folders
- Signed releases on GitHub that update in place

## Before a store release

- Complete the open checks on real devices and servers in [Testing](TESTING.md)
- Test with other phones, galleries, Android versions and Nextcloud servers
- Let someone who does not know Nextcloud set up and use the app
- Publish a privacy policy and store texts with screenshots
- Review accessibility with a screen reader and large text
- Add a verified Gradle wrapper for outside contributors
- Decide between Play Store, F-Droid or both

## Later, only if it proves useful

- Optional smarter title suggestions
- Links with a password
- Other cloud storage besides Nextcloud
- A separate Nextcloud account with fewer rights

## Not planned

No gallery or photo editor, no upload or sync engine, no backup, no server component.
