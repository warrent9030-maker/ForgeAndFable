# Forge & Fable site (GitHub Pages)

Single-page marketing site + privacy policy, served from this `docs/` folder.

## Enable Pages

1. Repo **Settings → Pages**
2. Source: **Deploy from a branch**
3. Branch: `main` (or this PR’s branch for a preview), folder: `/docs`
4. Save

Project URL until a custom domain is live:

`https://warrent9030-maker.github.io/ForgeAndFable/`

## Custom domain (`forgeandfable.com`)

When DNS is ready:

1. Add a `CNAME` file in this folder containing:

   ```
   forgeandfable.com
   ```

2. Point DNS at GitHub Pages (`A`/`AAAA` for apex, or `CNAME` for `www`).
3. In Pages settings, set the custom domain and enable HTTPS.
4. Update `_config.yml`:

   ```yaml
   url: https://forgeandfable.com
   baseurl: ""
   ```

## Local preview

```bash
cd docs
# if you have Bundler/Jekyll:
jekyll serve --baseurl /ForgeAndFable
```

Open `http://127.0.0.1:4000/ForgeAndFable/`.
