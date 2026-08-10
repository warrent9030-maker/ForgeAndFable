# Forge & Fable TODO

## Core fixes completed

- [x] Wire pasted JSON scraper import into the Sources screen.
- [x] Validate scraper configs before saving and show visible import feedback.
- [x] Treat scraper URL import as an explicit follow-up with a clear user message.
- [x] Show provider delete/retry feedback instead of silently mutating state.
- [x] Surface TorBox failures and empty states in Discover.
- [x] Preserve partial Discover search results while showing source failures.
- [x] De-duplicate Discover search results by source identity and normalized title/author fallback.
- [x] Refresh audiobook playback position continuously while playing.
- [x] Keep audiobook playback alive when leaving the Library screen.
- [x] Add focused unit tests for scraper validation, scraper import, and Discover result de-duplication.

## Reader follow-up

- [x] Add real EPUB parsing and chapter extraction.
- [x] Render EPUB chapter HTML safely with reader typography controls.
- [x] Add PDF rendering with Android `PdfRenderer`.
- [x] Persist page/chapter position separately from audiobook position.
- [x] Add chapter/page navigation controls.
- [ ] Add bookmarks and resume affordances.
- [x] Integrate font size and font family settings into reader display.

## Future polish

- [x] Add remote URL scraper import with safe fetch, timeout, validation, and preview before save.
- [ ] Add undo for provider deletion by restoring the deleted config.
- [ ] Add per-source loading indicators in Discover search.
- [ ] Add TorBox test-connection action in Settings.
- [ ] Add instrumentation coverage for Room migrations and progress persistence.
- [x] Replace Discover's static mini-player sample with shared player state.
