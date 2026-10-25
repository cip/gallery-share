# Conservative matching of selected gallery images

The initial matching feature queries a single candidate path based on filename. The next iteration accepts up to 20 explicitly configured remote source directories (one per line), and defines a candidate-resolution model.

## Safety and confidence

- No remote result: missing **at configured locations**, which is not proof that FolderSync has not run.
- One filename hit: unverified filename candidate.
- Multiple filename hits: ambiguous. Never choose the first.
- One matching-size hit: filename and byte size agree, but this **still is not cryptographic identity**.
- Multiple matching-size hits: ambiguous.
- No stable local size / absent remote size: unverified.

The production Android-to-Nextcloud adapter must ultimately supply file sizes from Android ContentResolver and read-only Nextcloud metadata (e.g., PROPFIND), not infer sizes from display names. Only when cross-provider mapping is dependable may the app enable server-side COPY. Always verify source identity using appropriate additional evidence before mutations.

All checks remain read-only. FolderSync is never invoked or replaced.

## Current delivery boundary

This change introduces the multi-root configuration parser and a tested, deterministic matching model. **The running app now checks multiple configured directories using read-only HEAD**, and shows ambiguous results when the filename is found in more than one directory. It does **not yet use remote byte-size metadata or the size-aware model**. Wiring an actual metadata-capable network adapter and richer ambiguity UX is the next implementation step.
