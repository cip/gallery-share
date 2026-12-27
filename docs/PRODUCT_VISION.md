# Product vision

## The job to be done

"When someone asks me for photos from a birthday, holiday, or shared event, I want to select them in the Android gallery that I already use and send one cloud link, without finding them again in a cloud file manager, manually copying them, or risking my originals."

This is the *primary product definition*. Every feature decision should be judged against it.

### Birthday party acceptance test

After one-time setup, compare the sender's active work with sharing the same selection directly in WhatsApp. Count taps, typing, app switches and time requiring attention. The target is no extra sender effort. No naming, technical checks, cloud browsing or recipient setup should be required in the normal flow.

The sender's job ends when the message is sent. Turn off the sender's phone. Later, on another network, a family member should be able to open the link in a mobile browser, browse the photos, save a favorite and download the whole set without help. No account, additional app, nearby device, pairing, VPN or changes to phone settings. Test with someone unfamiliar with Nextcloud. If they need instructions, record where they got stuck. A successful API response alone cannot establish this.

## Why existing workflows fail

A user's photos may already have a reliable, scheduled upload into cloud storage. Yet sharing a handful of them often requires: finding them again in an unrelated folder hierarchy, creating a share folder, attempting to **copy** (not move), creating a link, and later cleaning up. An ambiguous/truncated copy-versus-move UI can cause catastrophic mistakes: moving originals into disposable share folders and deleting them during cleanup.

Sending images directly by messenger is far easier, but can be undesirable because of compression, duplicated transfers, and lack of a persistent cloud link. Gallery Share aims to make **link-based sharing comparably effortless**.

## Core experience

**Starting point:** User has selected 1–many pictures in the phone's existing gallery.

**Happy path:** Share → Gallery Share → short confirmation/progress → one link → recipient app.

**Missing photo path:** Show how many are not yet in the cloud → ask the user to run their usual sync (initially FolderSync is documented, not integrated) → Check again → continue. Selection is retained; no uploading or implicit sync by our app.

**Failure path:** Explain the failed step, preserve selection, and allow safe retry. Never present a partly populated folder as a completed share without user acknowledgement.

**Cleanup path:** Remove only app-managed disposable share content and its share link. Originals are unaffected.

## Target users and boundaries

- People comfortable with **Android Gallery**, but not necessarily with Nextcloud internals.
- People with existing photo-to-cloud workflows (scheduled upload, managed Nextcloud, possibly another cloud provider later).
- Privacy- and control-conscious people who prefer sharing a link to images on their own storage.
- Initial provider: Nextcloud via standard public APIs, with no server-side plugin and no self-hosted middleware.
- Avoid hard-coding one vendor, one phone model, one FolderSync directory mapping, one language, or one account layout.

## Product principles (non-negotiable)

1. **Gallery-first:** No mandatory in-app photo browser.
2. **One goal, one link:** Sharing selected photos must be straightforward.
3. **Originals are immutable to Gallery Share:** Read source images, never mutate them.
4. **Disposable copies are explicitly separate:** No share content placed in the source tree.
5. **No second sync system:** The user controls when regular synchronization occurs.
6. **Transparent action:** Every mutation is intentional, narrowly scoped, and recoverable.
7. **Zero magic at the expense of correctness:** An unmatched image should never silently map to another person's photo.
8. **Broad usability:** A working app-store experience, not a project-specific script.

## UX quality bar

- The normal journey begins in the existing gallery and needs no manual cloud browsing.
- Minimal configuration once; no server path entry during everyday shares.
- Understandable copy that distinguishes "Not backed up yet" from "Cannot identify matching cloud file."
- Visible copy progress and reliable recovery after interruption.
- No surprise transfers of full-resolution images from phone to cloud.
- No raw WebDAV terminology exposed in routine user flows.
- Accessible controls, large touch targets, and localization readiness.

## Success metrics

- Median taps and time from gallery selection to a shareable link.
- Share completion and recovery rates.
- Percentage of selected images matched unambiguously.
- Number of source writes/deletes/moves: **must always be zero**.
- Success on a fresh setup not using the original developer's environment.
- Real installation/distribution readiness, crash-free operation and useful error messages.

## Anti-goals

Do not drift into a full-fledged gallery, backup engine, photo editor, face recognition pipeline, or cloud drive client merely because these are interesting engineering problems. Improvements must directly serve the sharing journey or foundational safety.

## Open questions

- What exact metadata and URI access does Samsung Gallery provide through Android sharing?
- What are the actual FolderSync source/remote path mappings on a user's installation?
- Which WebDAV and OCS share APIs and permissions does IONOS Managed Nextcloud expose?
- Can images in varied folders be matched safely without expensive full cloud scans?
- How should duplicate filenames, edited photos, and modified EXIF metadata be handled?
- Store distribution: Play Store first, F-Droid later, or both? Decide once implementation is stable.
