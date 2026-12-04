# Security policy

## Reporting a vulnerability

If you find a security issue in Forge & Fable, please report it privately through a GitHub security advisory on this repository, rather than opening a public issue. Include what you found, where it is, and how to reproduce it if you can. Do not include real credentials or personal data in the report.

## What is in scope

The app is local-first: library data lives on the device, and network requests go directly from the device to services the user chose, such as TorBox, Real-Debrid, Audible catalogue endpoints, Open Library, Google Books, or a custom API source the user defined.

Please note:

- TorBox, Real-Debrid, and custom scraper credentials are supplied by the user at runtime and kept in Android Keystore-backed encrypted preferences. They are never in this repository.
- The debug keystore in `app/keystores/` is deliberately committed so contributors and CI sign debug builds identically. Its password is public in `app/build.gradle.kts`. It must never be used for a Play upload. The upload keystore lives outside the repo.
- `keystore.properties` is gitignored. Only `keystore.properties.example`, with placeholder values, is committed.

If you are unsure whether something is a vulnerability, report it privately anyway and it will be looked at.
