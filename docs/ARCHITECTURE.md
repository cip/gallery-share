# Architecture and security

This describes the app as it is. The [ADRs](adr/README.md) explain why.

## System boundaries

- The **Android gallery** owns the selection of photos and videos.
- **FolderSync or another existing tool** uploads the originals.
- **Gallery Share** finds the originals in Nextcloud, has the server copy them into a separate share folder and creates one public link.
- **Nextcloud** stores the files and is used through its WebDAV and OCS interfaces. There is no server plugin and no backend of our own.

```text
/Photos/2026/2026-12/...              photo folders, read only
/GalleryShare/                        share folder
  Readme.md, .gallery-share.json      explanation and marker
  Photos 2026-12-28 <random>/         one app folder per share, never published itself
    Birthday/                         published folder: copies and a Readme for recipients
```

All folders are configurable. The share folder and the photo folders must not contain each other.

## Code

| Part | Task |
| --- | --- |
| `SharesActivity` | Main screen: list of links, send, copy, remove one or several |
| `ShareActivity` | Sheet above the gallery: receives the selection, creates and sends a link |
| `SettingsActivity` | Connection, folders, setup check, licenses |
| `domain/` | Pure rules: sharing steps (`SharingReducer`), path checks (`PathSafety`), texts for recipients |
| `data/LinkPublisher` | Runs one share from matching to the verified link |
| `data/ShareManager` | Lists and removes shares of the current account |
| `data/ShareClient` | The only component that changes anything in Nextcloud |
| `data/SecureConnectionStore` | Encrypted settings and share records |

The user interface uses plain Android views. The only library besides the Kotlin standard library is OkHttp.

## Creating a link

1. Read name, size and type of every selected file while Android grants access. If the type of any file is not photo or video, stop.
2. Find each file below the photo folders by name and exact size. Stop and name every file that is missing, different or found more than once.
3. Record the share, then create its folder.
4. COPY each file on the server. The observed ETag must still match, and existing files are never overwritten.
5. Compare the complete folder with the expected names and sizes.
6. Create a read-only link and open it once without credentials. Only then offer it.

A repeated attempt reads the state of the server first and continues in the same folder if it is still as expected.

## Removing links

Links are removed one after another. For each one the app revokes the link, confirms that, lists the folder again and deletes it only if it contains nothing but the recorded files. Otherwise the folder stays and the app says so. If the server cannot be used at all, for example because it rejects the sign-in, the remaining links are not tried. A record is deleted only after the server confirmed the removal, so it can be repeated.

## Invariants

- **S1** All writes go strictly below the share folder.
- **S2** Nothing below a photo folder is written, deleted, renamed, moved or overwritten.
- **S3** Copies come only from matched originals and go only into folders created by this app.
- **S4** Only folders recorded as created by this app are deleted, never the share folder itself.
- **S5** A link is offered only for a complete and verified share.
- **S6** Retries read the server state first and never overwrite.
- **S7** Photos and videos are never uploaded, and no sync is started. The only uploads are the marker and Readme files.
- **S8** Missing or ambiguous matches stop the share instead of guessing.

`ShareFolders` and `ShareClient` enforce the path rules directly before each request, not only the user interface.

## Credentials and data

- Settings and share records are encrypted with AES-GCM and a key in the Android Keystore. Backups are disabled, because the key cannot be restored on another device.
- A saved password is never shown again. Leaving the field empty keeps it.
- Only `https://` addresses are accepted, and redirects are not followed.
- Error details contain only the request method and a status or error type. Passwords, addresses, file names and links are not logged.
- Previews in My links are loaded from the user's server and kept in memory only.

**Known limit:** the app password gives access to the whole account. The rules above are enforced by the app, not by the server.
