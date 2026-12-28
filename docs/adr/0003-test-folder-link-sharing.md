# 0003 — Share links from configured photo folders

- Status: Proposed
- Issue: [#8 — Safe copies](https://github.com/cip/gallery-share/issues/8), [#9 — One link](https://github.com/cip/gallery-share/issues/9)
- Decision date and review: Pending
- Supersedes / superseded by: None

## Context

Sharing started with disposable test folders only. The maintainer then confirmed link creation and removal on the managed server (2026-12-27), so that restriction was lifted. [ADR 0001](0001-photo-identity.md) defines how photos are matched.

## Decision

Link sharing requires at least one photo folder and a share folder outside all of them. If the share folder is missing, the app creates it and any missing parent after the user agrees.

Photos are found at any depth below the photo folders, so new month folders need no settings change. One WebDAV `SEARCH` per folder and 25 names returns path, size and ETag. A name and size found at more than one path stops the share and lists the paths, as [ADR 0001](0001-photo-identity.md) requires. A full result page also stops. If the server does not support `SEARCH`, only files directly in the entered folders are found, and the app says so.

`ShareClient` is the only writer. It allows MKCOL and COPY strictly below the share folder and creation of a read-only link. It has no MOVE and never uploads photos. Besides the Readme for recipients described below, setup puts two fixed files into the share folder after the user agrees: a Readme for people and `.gallery-share.json` (`app`, `format`, `created`, `url`) as a marker. `If-None-Match: *` prevents replacing files. Without a marker, a folder with anything except app folders and the Readme blocks sharing until the user confirms it. The marker prevents mistakes. It does not authorize deletion, which still needs a local record. No share list is stored there, because the random folder names and Nextcloud's own link list already identify the shares. For each photo it compares filename and size and sends the observed ETag as `If-Match` with `Overwrite: F` on COPY. Before publication the folder must contain exactly the expected names and sizes. The link must be read-only, have no password and open without credentials.

Removal works on recorded folders of the current account. It revokes and confirms the link first, lists the folder again, and deletes only that folder if every entry matches the recorded names and sizes. Shares from earlier previews have no file list, so every entry must match an existing original. Otherwise the folder stays. The record remains until the server confirms removal. If the folder was moved or renamed in Nextcloud, its link is found by the random folder name or recorded address and revoked, while the copies stay.

Each share is a random app folder with one titled folder inside. Only the titled folder is published, so recipients see the title and not the random name. It holds the copies and a `Readme.md` with a notice, a link to download everything and saving instructions in the chosen languages. Because it contains the public address, the Readme is uploaded after link creation, with `If-None-Match: *`. All photos are complete before that, and the link is offered only after the Readme is confirmed. Removal deletes the app folder only if it contains nothing but this titled folder. Earlier shares without a titled folder stay supported.

Links can end after 7 or 30 days. The app promises recipients the last full day and requests the following day as expiration, because servers may end a link at the start of that date. If the server reports an earlier end, the link is not offered. Expired copies stay until the user removes the entry.

An encrypted record stores the random folder name before MKCOL and the publication attempt before the link request. Retries read the server state first. Requests that change nothing are repeated once after a lost connection, writes never. No photo is copied into a folder again after a publication attempt. If a link was replaced, the Readme would be stale, so a new folder is used. Unexpected contents lead to a new folder.

## Alternatives

- Uploading from the phone would create a second sync system.
- Listing every subfolder works without `SEARCH`, but transfers the metadata of the whole photo collection.
- Deriving month folders from a name pattern would tie the app to one folder layout.

## Consequences

A run handles at most 100 photos and transfers only metadata. Stored copies are checked by name and size, not read again. Abandoned folders stay in the list for removal. A file added between the last listing and DELETE would be deleted too, but normally remains in the Nextcloud trash. Forgetting the configuration also deletes the local share records. The account credential itself is not restricted to these folders.

## Verification

JVM tests run the production code against a stateful provider with lost requests, lost responses and server errors. Live checks must confirm `If-Match` on COPY, link permissions and anonymous access, and compare the source files before and after. The managed server accepted `SEARCH` in the setup check, and creating the share folder from the app worked (maintainer reports, 2026-12-27).
