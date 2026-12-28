---
name: android-share
description: Implement and verify Android SEND/SEND_MULTIPLE interactions from gallery apps.
---
# Android gallery integration

Android Gallery owns image selection; our activity only receives `ACTION_SEND` and `ACTION_SEND_MULTIPLE` with `image/*`, `video/*` or `*/*` for mixed selections. Check the type of every file for `*/*` and never drop files silently. Inspect ClipData/EXTRA_STREAM and temporary URI permissions. Never assume a filesystem path can be derived from `content://` URIs, nor that streams remain accessible indefinitely. Preserve selection across lifecycle where legally possible and show explicit recoverable failures.

Test Samsung Gallery on a physical device and at least one other share sender; emulator synthetic intents are not equivalent to Samsung acceptance. No broad READ_MEDIA_IMAGES or READ_MEDIA_VIDEO permission is needed just to consume granted shares. No automatic uploads or backup.
