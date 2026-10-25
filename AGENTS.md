# Agent and contributor instructions

## Mission

Build **a small, safe, public-ready Android sharing utility**, not a new gallery or sync solution. Read [docs/PRODUCT_VISION.md](docs/PRODUCT_VISION.md) before proposing features. The real user needs to select photos in an existing Android gallery and send one link from already-synced cloud storage, without manual cloud UI work or risk of moving/deleting originals.

## Required boundaries

- Gallery selection via Android Share Intent.
- Nextcloud storage adapter first; design provider boundaries for future alternatives.
- FolderSync/existing software remains the only uploader of originals. **No app-driven source upload or auto-sync in MVP.**
- Configurable source mappings, separate app-owned share root, disjoint hierarchies.
- Source root: read only, never upload/delete/move/rename/overwrite.
- Destination: server-side copies, create public link, explicit bounded cleanup.
- Never implement fallback MOVE if COPY fails.
- Implement defensive path validation at the lowest mutating abstraction.
- Never log credentials or photo content.

## Engineering approach

- Follow Android-recommended Clean Architecture: UI/presentation, domain/use cases, repositories/provider adapters.
- Prefer dependency injection, pure domain rules, deterministic test fakes, and narrow APIs.
- Use model-based and property tests for API sequencing and safety; virtual time instead of slow sleeps.
- Keep test and build runtime appropriate for frequent CI.
- Document important decisions and external compatibility assumptions.
- Consider real-world permission and account variants; no hard-coded server URL, filename format, storage folder or device model.
- Any PR changing file mutation code must explicitly report which safety properties/tests were exercised.

## Product-driven review checklist

1. Does the feature reduce steps from existing-gallery selection to one share link?
2. Does it preserve originals even with malicious input, interrupted jobs, or mistaken cleanup?
3. Does it avoid a parallel sync engine?
4. Could a nontechnical person configure and use it without editing code?
5. Does it move toward an installable store release, rather than a one-user prototype?
6. Are failures understandable and recoverable?

## Scope discipline

A new photo browser, face indexing, chat, custom server, and remote backup engine are not roadmap items. Escalate scope changes rather than quietly expanding the product.

## Initial development task

Validate Android multi-image share intent and managed Nextcloud API feasibility with dummy photos, then build the smallest reliable end-to-end flow. Do not claim store readiness until onboarding, hardening, multi-device validation, license, privacy policy, and release pipeline exist.

## Language

All committed documentation, code comments, UI source strings (English default), issue and PR descriptions should be written in English. Localized UI can be added as proper translations.

## Android build, emulator and model test workflow

Before editing Android behavior, read [docs/BUILD_AND_CI.md](docs/BUILD_AND_CI.md), [.opencode/skills/android-share/SKILL.md](.opencode/skills/android-share/SKILL.md) and [.opencode/skills/model-tests/SKILL.md](.opencode/skills/model-tests/SKILL.md). For CI/APK handoffs read [.opencode/skills/run-ci/SKILL.md](.opencode/skills/run-ci/SKILL.md).

Work in short-lived branches with reviewable PRs, verify the exact branch and commit, and **never autonomously merge**. Local Gradle checks are expected before push when tooling is available; if unavailable, explicitly disclose that and verify the actual pushed source in GitHub Actions instead. Emulator execution and real-device Samsung Gallery validation are separate gates. Keep all technical documentation, agent guidance and PR descriptions in English.
