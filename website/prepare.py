#!/usr/bin/env python3
"""Assembles website/docs from the Markdown files of the repository.

The READMEs stay the single source of truth. Relative links between them are rewritten to point to
the generated pages, and links to anything else (source files, directories) point to GitHub.
"""
import os
import posixpath
import re
import shutil
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
OUT = os.path.join(ROOT, "website", "docs")
REPO_URL = "https://github.com/deezer/caupain"
BRANCH = "main"

# source (relative to repo root) -> page (relative to docs dir)
PAGES = {
    "README.md": "index.md",
    "cli/README.md": "cli.md",
    "gradle-plugin/README.md": "gradle-plugin.md",
    "github-action/README.md": "github-action.md",
    "core/README.md": "core.md",
    "CHANGELOG.md": "changelog.md",
    "CONTRIBUTING.md": "contributing.md",
}
ASSET_EXTS = {".png", ".svg", ".jpg", ".jpeg", ".gif", ".webp"}
LINK = re.compile(r"(!?\[[^\]]*\]\()([^)\s]+)((?:\s+\"[^\"]*\")?\))")
FENCE = re.compile(r"^\s*(```|~~~)")
# Bare "#123" references (GitHub links them automatically, the site does not). Only matched after
# whitespace or "(", so the text of existing links such as "[#123](...)" is left alone.
ISSUE_REF = re.compile(r"(?<=[\s(])#(\d+)\b")
# Pages whose issue/PR references are turned into links
ISSUE_REF_SOURCES = {"CHANGELOG.md"}


def rewrite(source: str, text: str, assets: set) -> str:
    page = PAGES[source]
    src_dir = posixpath.dirname(source)
    out, in_fence = [], False
    for line in text.split("\n"):
        if FENCE.match(line):
            in_fence = not in_fence
        if not in_fence:
            line = LINK.sub(lambda m: m.group(1) + fix(m.group(2), src_dir, page, assets) + m.group(3), line)
            if source in ISSUE_REF_SOURCES:
                # /pull/N redirects to /issues/N when N is an issue
                line = ISSUE_REF.sub(lambda m: f"[#{m.group(1)}]({REPO_URL}/pull/{m.group(1)})", line)
        out.append(line)
    return "\n".join(out)


def fix(target: str, src_dir: str, page: str, assets: set) -> str:
    if re.match(r"^([a-z][a-z0-9+.-]*:|#|//)", target, re.I):
        return target
    path, _, anchor = target.partition("#")
    repo_path = posixpath.normpath(posixpath.join(src_dir, path))
    suffix = f"#{anchor}" if anchor else ""
    page_dir = posixpath.dirname(page)
    if repo_path in PAGES:
        return posixpath.relpath(PAGES[repo_path], page_dir or ".") + suffix
    full = os.path.join(ROOT, repo_path)
    if posixpath.splitext(repo_path)[1].lower() in ASSET_EXTS and os.path.isfile(full):
        assets.add(repo_path)
        return posixpath.relpath(repo_path, page_dir or ".") + suffix
    kind = "tree" if os.path.isdir(full) else "blob"
    return f"{REPO_URL}/{kind}/{BRANCH}/{repo_path}{suffix}"


def main() -> None:
    shutil.rmtree(OUT, ignore_errors=True)
    os.makedirs(OUT)
    assets: set = set()
    for source, page in PAGES.items():
        with open(os.path.join(ROOT, source), encoding="utf-8") as f:
            text = rewrite(source, f.read(), assets)
        with open(os.path.join(OUT, page), "w", encoding="utf-8") as f:
            f.write(text)
    for asset in assets:
        dest = os.path.join(OUT, asset)
        os.makedirs(os.path.dirname(dest), exist_ok=True)
        shutil.copy(os.path.join(ROOT, asset), dest)
    print(f"Generated {len(PAGES)} pages and {len(assets)} assets in {OUT}", file=sys.stderr)


if __name__ == "__main__":
    main()
