# Forge & Fable public docs

This folder is the GitHub Pages source for the Play Store privacy-policy URL.

## Enable Pages

1. GitHub repository → **Settings** → **Pages**.
2. Source: **Deploy from a branch**.
3. Branch: `main`, folder: `/docs`.
4. After the first deploy, the policy URL is:

`https://<owner>.github.io/<repo>/privacy-policy.html`

Paste that HTTPS URL into Play Console → App content → Privacy policy.

Do not use a GitHub blob or markdown URL as the Play policy link. If Play Console already points at a public policy hosted elsewhere, leave it.

## What is in this folder

- `index.md` - short landing page linking to the privacy policy.
- `privacy-policy.md` - the public privacy policy for Google Play.
- `provider-outages.md` - support and incident handling when TorBox, Real-Debrid, catalogues, or scrapers are down.
- `CHANGELOG.md` - what changed, newest first.
- `plans/`, `superpowers/`, `design/` - dated historical working material. See `archive/README.md` for what is current and what is historical.
