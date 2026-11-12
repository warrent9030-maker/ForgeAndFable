# Closed-test journeys and feedback template

For the live closed-testing track. Two parts: a template for reporting
problems, and a set of journeys that cover the app's riskiest paths.

Testers do not need to finish every journey. One real report with good
reproduction detail beats a full pass with none.

---

## Feedback template

Ask testers to report one problem per message, with these fields. Any
channel works (Discord, email); the fields are what matter.

```
App version:    (Play "What's new" or Settings → About, e.g. 0.1.0-alpha)
Device:         (e.g. Pixel 6a)
Android:        (e.g. Android 15)
What I did:     (numbered steps, from a fresh launch if possible)
Expected:       
Actual:         
Every time?     (always / sometimes / once)
Severity:       (can't use the app / feature broken / annoying / cosmetic)
```

- Screenshots or a screen recording help; `adb logcat` output helps more.
- **Never ask for or share** provider tokens, API keys, scraper secrets,
  signed download URLs, or backup files containing credentials. Redact
  them from logs and screenshots first. The app never needs them to
  reproduce a bug.

## Journeys

Ordered by value. J1–J4 are the core loop; later journeys can wait for a
second pass.

### J1 — First run and local audiobook

1. Fresh install → launch → reach the library.
2. Import a local audiobook file (no provider configured).
3. Open it → play → pause → resume → seek.
4. Use lock-screen / notification media controls.
5. Force-stop the app → relaunch → confirm position is restored.

### J2 — Ebook reading

1. Import an EPUB (and a PDF if easy).
2. Open → read a few pages → add a bookmark.
3. Rotate the device → position holds.
4. Force-stop → relaunch → reading position restored.

### J3 — Provider setup and download

1. Add a TorBox or Real-Debrid token in Settings.
2. Search a source → pick a result → start a download.
3. When it completes, disconnect from the network → play offline.

### J4 — Import → resume across the day

1. Play or read something, leave it partway.
2. Use the phone normally for a while (other apps, screen off).
3. Reopen → Continue section resumes the same position.

### J5 — Download recovery

1. Start a provider download.
2. Midway: enable airplane mode, then force-stop the app.
3. Reopen on network → transfer recovers or fails cleanly.
4. Cancel a download → restart the app → it stays cancelled.

### J6 — Airplane mode

1. With network off: launch, browse the library, try a source search.
2. Errors should be readable and calm; nothing should crash or hang.

### J7 — Backup and restore

1. Settings → export a backup.
2. Reinstall (or clear data) → import the backup.
3. Library and progress return; provider/scraper credentials must be
   re-entered (that is expected, not a bug).

### J8 — Playback interruptions

1. Screen off mid-chapter → audio continues.
2. Take a call → playback pauses and resumes sensibly.
3. Disconnect/reconnect Bluetooth → output follows the device.
4. If available: Android Auto cold start → browse → play.

### J9 — OPDS catalogue (if the tester uses one)

1. Add an OPDS feed → browse → acquire a book → open it.
2. Plain `http://` feeds should only work on home-network addresses.

---

## Weekly review loop

- Log each distinct report as an issue under the
  **Closed testing & reliability** project (WAR), with the template
  fields preserved. Duplicates get linked, not re-filed.
- Triage weekly: data loss or launch-blocking severity first,
  then feature-broken, then polish.
- Verify the Play participation requirement stays met: **12+ opted-in
  testers for the last 14 days** on personal accounts created after
  13 Nov 2023. As of 12 Nov 2026 this was satisfied (14+ testers, 2+
  weeks); re-check before applying for production access.
- Watch `docs/provider-outages.md` patterns: a report that matches a
  known provider failure mode is support, not a defect.
