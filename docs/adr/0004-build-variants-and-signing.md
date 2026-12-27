# 0004 — Install build variants side by side with separate protected keys

- Status: Proposed
- Issue: [#10 — Versioning and release CI](https://github.com/cip/gallery-share/issues/10)
- Decision date and review: Pending
- Supersedes / superseded by: Replaces the everyday role of the preview in [ADR 0002](0002-local-preview.md)

## Context

The maintainer used a locally built debug preview every day. Its package name came from a pull request, and CI builds had a new signature each time, so they could not update each other. The repository is public.

## Decision

| Variant | Package suffix | Built by | Key |
|---|---|---|---|
| Release | none | CI, manual run on `main` | release key |
| Debug | `.debug` | CI, `main` and pull requests | debug key |
| Local | `.local` | developer machine | Android default debug key |
| Test | `.devicetest` | CI or developer machine | Android default debug key |

Each variant has its own name, and every variant except Release has a letter and its own background in the icon. Instrumentation tests target only Test, because test tooling can uninstall its target.

Signing keys are never committed. The debug key is a repository secret, which pull requests from forks cannot read. The release key is a secret of the `release` environment, which only `main` can use. CI checks both certificates. Version codes are 1000 plus the run number of the one CI workflow.

Release can take over settings and link records from the old preview. It starts the preview's transfer screen for a result. Each app checks the other's package name and certificate, and the user must agree. The transfer never overwrites an existing configuration, and the release app has no exported import entry.

## Alternatives

- Committing the key, as in a private project, would let anyone sign updates for this app.
- One key for all builds would expose the release key to pull request code.
- Renaming the preview would lose its data without a transfer.

## Consequences

Losing the release key ends updates for installed apps, so it needs a backup outside GitHub and the phone. Changes to pull requests in this repository can read the debug key. A replaced or renamed workflow restarts run numbers and needs a higher base.

## Verification

An emulator test covers export, import and refusal to overwrite. Before use, confirm the transfer and a later in-place release update on a physical phone.
