# Play release notes — next upload

Draft for the next closed-testing upload. Nothing here has been uploaded or tagged.

## Before uploading: open questions

1. **versionCode must be 7 or higher, not 5.** `release/shipped-version-code.txt` on main says 4, but the closed-test checklist on `release/0.1.0-alpha-v7` records versionCode **6** (versionName `0.1.0-alpha`) uploaded to Alpha on 6 Sep 2026, and it mentions a v5 foreground-service video declaration. A `0.1.0-alpha-v7` branch also exists. Check the highest code in Play Console, upload above it, and raise `release/shipped-version-code.txt` to match. That file is not changed here.
2. **Resolved — Room schema 29 collision with the v6 build.** The v6 lineage (`c1ce0a8`) is on schema 29 with `library_items.stream_prepare_*` columns (identity hash `1cbbf2d8…`). Main's schema 29 (#156) only adds indexes (identity hash `aadb49e6…`). Room sees the same version on both, runs no migration, and fails its identity check, so a tester updating from v6 to a main build would likely crash at launch. [#160](https://github.com/warrent9030-maker/ForgeAndFable/pull/160), merged to main, adds schema 30, which reconciles both 29 shapes. Build the upload from `main` or a branch that contains `MIGRATION_29_30`.
3. **versionName — proposed `0.2.0`, not decided.** Earlier Play builds used `0.1.0-alpha`. BUILD.md's example uses `1.0.0`; `0.2.0` keeps `1.0.0` free for the production launch while this is still a closed test. Pass it with `-PversionName`.
4. **`BILLING` permission removed (#152).** Play Console may show the permission change on the new bundle. No declaration should be needed for a removed permission.

## versionCode 4 commit

The exact commit cannot be identified. The build was a manual local upload with no tag or recorded SHA. The only dated evidence is `docs/plans/2026-08-23-streaming-download-hardening.md` (added in `2767290`), which says versionCode 4 was already staged on 23 Aug 2026. That suggests main at or just before `f1ad02b` (merge of #64, 23 Aug 2026), possibly with uncommitted local changes. Confidence: low.

## What's new (en-US, current scope: changes since 12 Nov)

<en-US>
• Streamed audiobooks now have chapters
• EPUBs with embedded fonts open instead of showing a false DRM error
• A damaged EPUB shows how to fix it instead of crashing
• PDFs follow night mode, with a page slider, Go to page and contents
• Read Aloud no longer marks a book finished when no voice is available
• Your library moves with you to a new phone
• Faster library search and smoother scrolling while audio plays
• Reader screens stay readable on every page theme
</en-US>

## What's new (en-US, if this upload replaces the v6 build)

Testers on v6 have none of main's October features, so this version covers what they will actually see.

<en-US>
• Reader: page themes, highlights with notes, contents and search, Read Aloud
• PDF night mode and EPUB fixes, including books with embedded fonts
• Player: Up next, Skip silence, equalizer, bedtime sleep timer, volume boost
• Chapters for streamed audiobooks
• Home-screen widget and headphone resume
• OPDS catalogues and "Open with" import
• Your library moves with you to a new phone
• Faster library search and smoother scrolling
</en-US>

## Detailed notes

See the "Next Play upload" section of [docs/CHANGELOG.md](../docs/CHANGELOG.md). It covers #149–#156 and the EPUB resource crash fix (`008d34f`).
