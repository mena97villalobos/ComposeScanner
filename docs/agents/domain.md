# Domain Docs

How the engineering skills should consume this repo's domain documentation when exploring the codebase.

**Layout: single-context.** One `CONTEXT.md` and one `docs/adr/` directory, both at the repo root, covering the whole project (`scanner/`, `composeApp/`, `androidApp/`, `iosApp/`).

## Before exploring, read these

- **`CONTEXT.md`** at the repo root — the glossary / ubiquitous language for the project.
- **`docs/adr/`** — read the ADRs that touch the area you're about to work in.

If either of these doesn't exist, **proceed silently**. Don't flag their absence; don't suggest creating them upfront. The `/domain-modeling` skill (reached via `/grill-with-docs` and `/improve-codebase-architecture`) creates them lazily when terms or decisions actually get resolved.

## File structure

```
/
├── CONTEXT.md
├── docs/
│   ├── adr/
│   │   ├── 0001-expect-actual-for-platform-cameras.md
│   │   └── 0002-mlkit-on-android-vision-on-ios.md
│   └── agents/
├── scanner/
├── composeApp/
└── androidApp/
```

If this repo ever splits into genuinely separate bounded contexts, promote the root file to a `CONTEXT-MAP.md` pointing at one `CONTEXT.md` per context, and add context-scoped `docs/adr/` directories alongside them.

## Use the glossary's vocabulary

When your output names a domain concept (in an issue title, a refactor proposal, a hypothesis, a test name), use the term as defined in `CONTEXT.md`. Don't drift to synonyms the glossary explicitly avoids.

If the concept you need isn't in the glossary yet, that's a signal — either you're inventing language the project doesn't use (reconsider) or there's a real gap (note it for `/domain-modeling`).

## Flag ADR conflicts

If your output contradicts an existing ADR, surface it explicitly rather than silently overriding:

> _Contradicts ADR-0007 (Vision framework on iOS) — but worth reopening because…_
