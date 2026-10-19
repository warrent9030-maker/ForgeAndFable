# Forge & Fable public docs

This folder keeps the application's privacy-policy source and an optional GitHub Pages scaffold.

The **live policy URL configured in Play Console** is [Forge & Fable privacy information](https://warrent9030-maker.github.io/forgeandfable-privacy/). It was verified publicly accessible without authentication on 7 September 2026. No Pages setup is outstanding for the closed test. See [the current release checklist](CLOSED_TEST_RELEASE_CHECKLIST.md).

The ForgeAndFable GitHub repository is **private**. Its Pages site was recorded as disabled in August; it is not the live privacy-policy host. Play Console needs a **public** HTTPS page; a private GitHub blob or Pages URL that requires login will not work for users or reviewers.

If Play Console already points at a public policy hosted elsewhere, leave it. Only enable Pages here if the repo (or a public docs fork) can serve an unauthenticated page.

## Optional alternative hosting: enable Pages

1. GitHub repository → **Settings** → **Pages**.
2. Source: **Deploy from a branch**.
3. Branch: `main`, folder: `/docs`.
4. After the first deploy, the policy URL is:

`https://<owner>.github.io/<repo>/privacy-policy.html`

Paste that HTTPS URL into Play Console → App content → Privacy policy.

Do not use a GitHub blob/markdown URL as the Play policy link.
