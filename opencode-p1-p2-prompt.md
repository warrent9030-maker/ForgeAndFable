You are working on the ForgeAndFable Android audiobook app at /home/warren/ForgeAndFable on branch feature/p0-p1-p2-player-polish.

P0 is committed. P1 has 11 files changed, uncommitted. The build currently passes.

## Task 1: Fix P1 remaining issues

### 1a. Startup loudness preference
In ForgePlayerManager.kt, the LoudnessEnhancer is initialized but doesn't read the saved user preference. The class has a `userSettingsDao` field (or it may be injected via constructor). Wire initLoudnessEnhancer() or the init block to:
- Read `loudnessNormalizationEnabled` from the user settings on startup
- Call `setLoudnessNormalizationEnabled(savedValue)` after init

Check how other settings are read in ForgePlayerManager (like playback speed) and follow the same pattern.

### 1b. Accessibility audit
On PlayerScreen.kt and SettingsScreen.kt:
- Add `contentDescription` to all IconButtons: play/pause, skip forward 30s, skip back 10s, speed selector, sleep timer, chapter nav
- Add `semantics { liveRegion = LiveRegionMode.Polite }` to the title/author Text composables so screen readers announce track changes
- Ensure all touch targets are at least 48.dp (use Modifier.size(48.dp) or minimumInteractiveComponentSize())
- Add `focusable()` modifiers to transport controls for D-pad navigation

## Task 2: Build verification
Run: `JAVA_HOME=/usr/lib/jvm/java-17-openjdk ./gradlew assembleDebug -PversionCode=9999`
Fix any errors. The build MUST pass.

## Task 3: Commit P1
```bash
git add -A
git commit -m "P1: Loudness normalization, Android Auto, headphone auto-pause, a11y pass"
```

## Task 4: P2 features

### 4a. Time-of-day listening stat
Track which hours the user listens most. Look at how existing stats are tracked (there may be a ListeningSession entity or similar in Room). Add a query that groups listening time by hour of day. Surface it in whatever stats/analytics screen exists as "Peak listening time: [morning/afternoon/evening/night]" or a specific hour range.

### 4b. Per-book speed auto-persistence
When the user changes playback speed for a book, save that speed so it restores next time they open that book. Look at how the book entity (AudiobookEntity or similar) stores state. Add a `playbackSpeed` column if it doesn't exist, add a migration, and wire ForgePlayerManager to read/write the per-book speed instead of resetting to 1.0x.

### 4c. "Own your library" marketing copy
Find the Library screen's empty state (shown when no books). Replace or augment it with copy emphasizing the app's philosophy: no subscriptions, no DRM, no tracking, your books are yours. Keep it concise — 2-3 sentences max. Tone: confident, not preachy.

## Task 5: Build + commit P2
Build again with the same command. Then:
```bash
git add -A
git commit -m "P2: Time-of-day listening stats, per-book speed persistence, own-your-library copy"
```

## Important notes
- Kotlin + Jetpack Compose + Room + Media3 + Hilt
- JDK 17 required: JAVA_HOME=/usr/lib/jvm/java-17-openjdk
- Read AGENTS.md and PROJECT_MAP.md first for project structure
- When editing large files, read the relevant section first before making changes
- Verify each task compiles before moving to the next
