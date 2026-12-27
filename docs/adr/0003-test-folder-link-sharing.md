# 0003 — Limit link sharing to configured test folders

- Status: Proposed
- Issue: [#8 — Safe copies](https://github.com/cip/gallery-share/issues/8), [#9 — One link](https://github.com/cip/gallery-share/issues/9)
- Decision date and review: Pending
- Supersedes / superseded by: None

## Context

Copying and publication need live evidence before normal use. [ADR 0001](0001-photo-identity.md) defines how photos are matched.

## Decision

Only the local preview offers link sharing. It requires an explicit test photo folder and an existing, separate share folder. Neither is derived from the everyday source folders.

`ShareClient` is the only writer. It allows MKCOL and COPY strictly below the share folder and creation of a read-only link. It has no upload or MOVE. For each photo it compares filename and size and sends the observed ETag as `If-Match` with `Overwrite: F` on COPY. Before publication the folder must contain exactly the expected names and sizes. The link must be read-only, have no password and open without credentials.

Removal works on recorded folders of the current account. It revokes and confirms the link first, lists the folder again, and deletes only that folder if every entry matches the recorded names and sizes. Shares from earlier previews have no file list, so every entry must match an existing original. Otherwise the folder stays. The record remains until the server confirms removal. If the folder was moved or renamed in Nextcloud, its link is found by the random folder name or recorded address and revoked, while the copies stay.

An encrypted record stores the random folder name before MKCOL and the publication attempt before the link request. Retries read the server state first. A folder is never written again after a publication attempt. Unexpected contents lead to a new folder.

## Alternatives

Uploading from the phone would create a second sync system.

## Consequences

A run handles at most 100 photos and transfers only metadata. Stored copies are checked by name and size, not read again. Abandoned folders stay in the list for removal. A file added between the last listing and DELETE would be deleted too, but normally remains in the Nextcloud trash. Forgetting the configuration also deletes the local share records. The account credential itself is not restricted to these folders.

## Verification

JVM tests run the production code against a stateful provider with lost requests, lost responses and server errors. Live checks must confirm `If-Match` on COPY, link permissions and anonymous access, and compare the source files before and after. Lift the folder restriction only after removal has been confirmed on the live server.
