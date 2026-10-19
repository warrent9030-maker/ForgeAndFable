# Play reviewer access handoff

Updated 7 September 2026. The owner asked to reuse the existing demo JSON, prepare reviewer instructions, and leave the API key and resubmission to them.

## Existing source

- Source JSON: https://forge-and-fable-demo.warrent9030.workers.dev/source.json
- Catalogue: https://forge-and-fable-demo.warrent9030.workers.dev/catalog.json
- Name/version: Forge & Fable Demo, 1.1.0.
- Live verification: source and catalogue returned HTTP 200; `/search?q=Alice` returned the existing Alice audiobook (M4B) and ebook (EPUB).
- No new source or deployment was created. The existing source contains no provider API key. Provider download functionality requires a configured provider.
- Current SourcesViewModel supports fetching this HTTPS JSON URL before passing its contents through ScraperConfigImporter. Reviewers can paste the URL into Add Custom API Source, then choose Add Provider and confirm Add source.

## Console state

The original submission was withdrawn and all 15 changes remain pending. The sign-in details page has **Yes** selected for restricted functionality and an open entry titled **TorBox API key and Alice demo source**. Its instructions are filled in, but the entry is **not saved**: Google requires the full-access confirmation before Add succeeds. No API key was entered, retrieved or shared. The confirmation was left unchecked because working credentials still need to be supplied.

The owner should:

1. Enter a working dedicated test TorBox API key in the **Password** field. No app username is needed; leave Username blank. Ensure the provider account has the access needed to exercise the demo downloads and remains usable during review.
2. Verify the instructions and credentials provide the required reviewer access before checking Google's full-access confirmation.
3. Click **Add**, then the page-level **Save**.
4. Return to **Publishing overview** and submit the pending changes for review. No new AAB or version code is needed for these instruction changes.

Sign-in page: https://play.google.com/console/u/0/developers/8711154796117538037/app/4972683839107308915/app-content/testing-credentials

## Prepared instructions (483 characters)

No app login. The Password field contains the TorBox API key. In Sources > TorBox Integration, paste it into API Key, enable TorBox, tap Save provider keys, then Test TorBox Connection. Under Add Custom API Source paste https://forge-and-fable-demo.warrent9030.workers.dev/source.json then Add Provider > Add source > Sync Now. Open Library > Inbox; add/download the Alice audiobook or EPUB. Play audio and use notification controls, or read the EPUB. Local import needs no provider.

This text is preserved here in case the unsaved browser form is closed. Do not put the API key in this document, the JSON source, or the repository.
