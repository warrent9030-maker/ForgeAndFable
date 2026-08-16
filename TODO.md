# Forge & Fable deferred work

This file lists work that is genuinely not complete. Implemented features belong in the current source map and changelog, not in this list.

## Product polish

- Add finer-grained loading indicators for individual catalogue/source providers.
- Add chapter/page progress sync between an audiobook and ebook edition of the same title, so switching formats resumes at the equivalent position.
- Add richer structured source-quality signals where a provider supplies reliable data.
- Expand manual metadata editing for narrator, language, edition, release date, and artwork selection.
- Improve queue-level pause/resume controls and notification actions while preserving cancellation semantics.

## Validation and operations

- Add broader device coverage for Media3 service restoration, WorkManager recovery, notification actions, FileProvider sharing, and reader flows.
- Add a protected production signing/distribution workflow; current release APKs are unsigned and CI publishes a debug alpha build.
- Review and document support/incident handling for third-party provider outages.

## Boundaries

Do not add a Forge & Fable account backend, analytics, telemetry, or a server-side credential store as a shortcut. The app remains local-first and optional third-party integrations remain explicit.
