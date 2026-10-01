# Forge & Fable deferred work

This file lists work that is genuinely not complete. Implemented features belong in the current source map and changelog, not in this list.

## Validation and operations

- Add broader device coverage for Media3 service restoration, WorkManager recovery, notification actions, FileProvider sharing, and reader flows.
- CI still publishes a debug alpha and builds an **unsigned** release AAB. A Play upload keystore exists off-git (`FORGE_RELEASE_*` / `keystore.properties`); injecting those secrets into a protected workflow is still deferred.

## Boundaries

Do not add a Forge & Fable account backend, analytics, telemetry, or a server-side credential store as a shortcut. The app remains local-first and optional third-party integrations remain explicit.
