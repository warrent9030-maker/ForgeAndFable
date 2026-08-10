# Debrid cache-aware stream

## Goal
Prefer and play scraper magnets that TorBox/Real-Debrid already have cached, without forcing a full local download first.

## Scope
1. Parse scraper `debridCache` as boolean or `{torbox, realdebrid}` into source detail labels.
2. Boost recommendation ranking for sources cached on an enabled provider.
3. On Play/Stream when no direct HTTP stream exists: if the recommended magnet is cached (scraper hint and/or TorBox `checkcached`), add it to the provider, wait until files are ready, then stream via debrid URLs.
4. Keep Add & Download for uncached magnets / explicit downloads.

## Non-goals
- Batch live-checking every search result via TorBox API (too chatty).
- Changing TorBox account / billing behavior.
