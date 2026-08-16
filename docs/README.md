# Forge & Fable public docs

This folder is the GitHub Pages source for a Play Store privacy-policy URL.

The ForgeAndFable GitHub repository is **private**. GitHub Pages is not enabled (`has_pages: false`), and `https://warrent9030-maker.github.io/ForgeAndFable/` returns 404. Play Console needs a **public** HTTPS page; a private GitHub blob or Pages URL that requires login will not work for users or reviewers.

If Play Console already points at a public policy hosted elsewhere, leave it. Only enable Pages here if the repo (or a public docs fork) can serve an unauthenticated page.

## Enable Pages

1. GitHub repository → **Settings** → **Pages**.
2. Source: **Deploy from a branch**.
3. Branch: `main`, folder: `/docs`.
4. After the first deploy, the policy URL is:

`https://<owner>.github.io/<repo>/privacy-policy.html`

Paste that HTTPS URL into Play Console → App content → Privacy policy.

Do not use a GitHub blob/markdown URL as the Play policy link.
