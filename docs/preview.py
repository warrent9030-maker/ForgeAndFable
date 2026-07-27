#!/usr/bin/env python3
"""Preview the Forge & Fable docs site without installing Jekyll.

Usage (from the repository root):

    python3 docs/preview.py

Then open http://127.0.0.1:4000/ForgeAndFable/
Stop with Ctrl+C.
"""

from __future__ import annotations

import json
import re
import shutil
import sys
import tempfile
from datetime import datetime, timezone
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT = Path(__file__).resolve().parent
REPO = ROOT.parent
HOST = "127.0.0.1"
PORT = 4000
BASE = "/ForgeAndFable"


def load_product_config() -> dict:
    # Keep in sync with docs/_config.yml product: block
    return {
        "title": "Forge & Fable",
        "description": (
            "Your debrid audiobooks, beautifully organised. Connect TorBox or Real-Debrid, "
            "download to your Android device, and listen in a polished local library."
        ),
        "url": "http://127.0.0.1:4000",
        "baseurl": BASE,
        "product": {
            "version_name": "0.1.0-alpha",
            "latest_tag": "v0.1.0-alpha.20260708.224",
            "min_android": "Android 8.0 (API 26)+",
            "package_debug": "com.forgeandfable.debug",
            "apk_name": "app-debug.apk",
            "apk_sha256": "da5323cc197368364e2ffe40f8872615f0573162d20e60aebbe7d52bf92a5552",
            "github_repo": "https://github.com/warrent9030-maker/ForgeAndFable",
            "github_releases": "https://github.com/warrent9030-maker/ForgeAndFable/releases",
            "github_latest": "https://github.com/warrent9030-maker/ForgeAndFable/releases/latest",
            "github_issues": "https://github.com/warrent9030-maker/ForgeAndFable/issues",
            "apk_direct": (
                "https://github.com/warrent9030-maker/ForgeAndFable/releases/"
                "download/v0.1.0-alpha.20260708.224/app-debug.apk"
            ),
            "contact_email": "warrent9030@gmail.com",
        },
    }


def deep_get(obj, path: str):
    cur = obj
    for part in path.split("."):
        if isinstance(cur, dict) and part in cur:
            cur = cur[part]
        else:
            return ""
    return cur


def relative_url(site: dict, path: str) -> str:
    if not path.startswith("/"):
        path = "/" + path
    return site["baseurl"] + path


def absolute_url(site: dict, path: str) -> str:
    if str(path).startswith("http"):
        return str(path)
    return site["url"] + relative_url(site, path)


def parse_front_matter(raw: str) -> tuple[dict, str]:
    if not raw.startswith("---"):
        return {}, raw
    parts = raw.split("---", 2)
    meta: dict = {}
    for line in parts[1].splitlines():
        if ":" in line:
            key, value = line.split(":", 1)
            meta[key.strip()] = value.strip()
    return meta, parts[2]


def liquid(text: str, site: dict, page: dict) -> str:
    full_title = (
        f"{page['title']} · {site['title']}"
        if page.get("title") and page.get("title") != site["title"]
        else site["title"]
    )
    page_title = page.get("title") or site["title"]
    page_description = page.get("description") or site["description"]

    pattern_if = re.compile(
        r"\{%\s*if\s+page\.title\s+and\s+page\.title\s*!=\s*site\.title\s*%\}"
        r"(.*?)\{%\s*else\s*%\}(.*?)\{%\s*endif\s*%\}",
        re.S,
    )

    def if_repl(match: re.Match) -> str:
        if page.get("title") and page.get("title") != site["title"]:
            return match.group(1)
        return match.group(2)

    text = pattern_if.sub(if_repl, text)
    text = re.sub(r"\{%\s*assign\s+.*?%\}", "", text)

    def include_repl(match: re.Match) -> str:
        name = match.group(1).strip()
        return (ROOT / "_includes" / name).read_text(encoding="utf-8")

    text = re.sub(r"\{%\s*include\s+([^\s%]+)\s*%\}", include_repl, text)
    text = text.replace("{{ full_title }}", full_title)
    text = text.replace("{{ page_title }}", page_title)
    text = text.replace("{{ page_description }}", page_description)

    def expr_repl(match: re.Match) -> str:
        expr = match.group(1).strip()
        parts = [part.strip() for part in expr.split("|")]
        primary = parts[0]
        value = ""
        if (primary.startswith("'") and primary.endswith("'")) or (
            primary.startswith('"') and primary.endswith('"')
        ):
            value = primary[1:-1]
        elif primary.startswith("site.product."):
            value = deep_get(site["product"], primary[len("site.product.") :])
        elif primary.startswith("site."):
            value = deep_get(site, primary[5:])
        elif primary.startswith("page."):
            value = page.get(primary[5:], "")
        for filt in parts[1:]:
            if filt.startswith("default:"):
                default = filt.split(":", 1)[1].strip()
                if value in (None, ""):
                    if default.startswith("site."):
                        value = deep_get(site, default[5:])
                    else:
                        value = default.strip("'\"")
            elif filt == "relative_url":
                value = relative_url(site, str(value))
            elif filt == "absolute_url":
                value = absolute_url(site, str(value))
            elif filt == "jsonify":
                value = json.dumps(value)
            elif filt.startswith("date:"):
                fmt = filt.split(":", 1)[1].strip().strip("'\"")
                value = datetime.now(timezone.utc).strftime(fmt)
        return "" if value is None else str(value)

    return re.sub(r"\{\{\s*(.*?)\s*\}\}", expr_repl, text)


def render_page(site: dict, layout: str, src: Path, dest: Path) -> None:
    meta, body = parse_front_matter(src.read_text(encoding="utf-8"))
    page = {
        "title": meta.get("title", site["title"]),
        "description": meta.get("description", site["description"]),
        "url": "/" if src.name == "index.html" else "/privacy-policy/",
    }
    wrapped = layout.replace("{{ content }}", "___CONTENT___")
    page_html = liquid(wrapped, site, page)
    body_html = liquid(body, site, page)
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_text(page_html.replace("___CONTENT___", body_html), encoding="utf-8")


def build(out: Path) -> None:
    if out.exists():
        shutil.rmtree(out)
    site_root = out / "ForgeAndFable"
    site_root.mkdir(parents=True)
    site = load_product_config()
    layout = (ROOT / "_layouts" / "default.html").read_text(encoding="utf-8")
    render_page(site, layout, ROOT / "index.html", site_root / "index.html")
    render_page(
        site,
        layout,
        ROOT / "privacy-policy.html",
        site_root / "privacy-policy" / "index.html",
    )
    shutil.copytree(ROOT / "assets", site_root / "assets")
    (site_root / "robots.txt").write_text((ROOT / "robots.txt").read_text(encoding="utf-8"))
    (site_root / "sitemap.xml").write_text(
        "<?xml version='1.0' encoding='UTF-8'?>\n"
        "<urlset xmlns='http://www.sitemaps.org/schemas/sitemap/0.9'>\n"
        f"  <url><loc>{absolute_url(site, '/')}</loc></url>\n"
        f"  <url><loc>{absolute_url(site, '/privacy-policy/')}</loc></url>\n"
        "</urlset>\n",
        encoding="utf-8",
    )


def main() -> int:
    out = Path(tempfile.mkdtemp(prefix="forgeandfable-site-"))
    try:
        build(out)
        print("Preview ready.")
        print(f"Open: http://{HOST}:{PORT}{BASE}/")
        print("Press Ctrl+C to stop.\n")

        class Handler(SimpleHTTPRequestHandler):
            def __init__(self, *args, **kwargs):
                super().__init__(*args, directory=str(out), **kwargs)

            def log_message(self, fmt: str, *args) -> None:
                sys.stderr.write("%s - %s\n" % (self.address_string(), fmt % args))

        server = ThreadingHTTPServer((HOST, PORT), Handler)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            print("\nStopped.")
        finally:
            server.server_close()
    finally:
        shutil.rmtree(out, ignore_errors=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
