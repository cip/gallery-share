# Architecture decision records

Use an ADR when a choice affects photo safety, provider contracts, identity, persistence, recovery, architecture or release compatibility and would be costly to reverse. Routine fixes and UI wording belong in the PR. The [implementation plan](../MVP_0.2.0.md) tracks delivery; ADRs explain why a design was chosen.

## Index

| ID | Decision | Status |
| --- | --- | --- |
| [0001](0001-photo-identity.md) | Verify photo identity before server-side copying | Accepted |
| [0002](0002-local-preview.md) | Preserve the local preview signing identity and settings | Superseded |
| [0003](0003-test-folder-link-sharing.md) | Share links from configured photo folders | Proposed |
| [0004](0004-build-variants-and-signing.md) | Install build variants side by side with separate protected keys | Proposed |
| [0005](0005-videos.md) | Share videos like photos | Proposed |

## Workflow

1. **Check existing decisions.** Search the index and related issues. Follow accepted records and the repository's [safety boundaries](../../AGENTS.md#required-boundaries). An ADR cannot waive those boundaries.
2. **Propose.** Copy [template.md](template.md) to `NNNN-short-title.md` using the next unused four-digit number. Write in English, one decision per file. Start as `Proposed`, link the issue and add an index row in the same PR. Resolve numbering conflicts before merge.
3. **Review.** Link the ADR from the PR. Compare alternatives, failure modes, safety implications, migration and verification. Separate observations from assumptions and provide sanitized evidence. A proposal may merge for discussion; it is not approval to ship the choice.
4. **Decide.** After explicit maintainer approval, record `Accepted` with the decision date and review link in the record and update the index. Record a declined proposal as `Rejected` with the rationale. Link the accepted ADR from implementation PRs and report verification results.
5. **Revisit.** Preserve historical decisions. For a substantive change, propose a new ADR with a `Supersedes` link. Once accepted, mark the old record `Superseded`, link back to its replacement and update both index rows. Never reuse an ID.
