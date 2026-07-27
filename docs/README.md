# Forge & Fable site (GitHub Pages)

Single-page marketing site + privacy policy, served from this `docs/` folder.

## Enable Pages

1. Repo **Settings → Pages**
2. Source: **Deploy from a branch**
3. Branch: `main`, folder: `/docs`
4. Save

Project URL until a custom domain is live:

`https://warrent9030-maker.github.io/ForgeAndFable/`

## Local preview (easiest — no Jekyll)

From the **repository root** on your computer:

```bash
git fetch origin
git checkout feature/forge-fable-website-improvements
python3 docs/preview.py
```

Then open this in your browser:

[http://127.0.0.1:4000/ForgeAndFable/](http://127.0.0.1:4000/ForgeAndFable/)

Stop the preview with `Ctrl+C`.

You only need Python 3 (already on macOS/Linux; on Windows use Python from python.org or `py docs/preview.py`).

## Local preview with Jekyll (optional)

```bash
cd docs
jekyll serve --baseurl /ForgeAndFable
```

Open `http://127.0.0.1:4000/ForgeAndFable/`.

## Custom domain (`forgeandfable.com`)

When DNS is ready:

1. Add a `CNAME` file in this folder containing `forgeandfable.com`
2. Point DNS at GitHub Pages
3. Update `_config.yml`:

   ```yaml
   url: https://forgeandfable.com
   baseurl: ""
   ```

4. Update `robots.txt` sitemap URL accordingly
