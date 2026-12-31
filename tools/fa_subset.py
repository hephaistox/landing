#!/usr/bin/env python3
"""Font Awesome cut down to the icons the pages use (socle:REQ-SOB-004).

The full Font Awesome Free is the npm package package.json names, installed by `npm ci`. This script keeps, in resources/public/fontawesome/, only the CSS rules and the glyphs of the icons that a page, a
fragment or a script of resources/public names (`fa-<icon>`), as woff2 only.

Run it after adding or removing an icon, or updating the package:  pip install fonttools brotli && python3 tools/fa_subset.py
"""
import glob
import re
import subprocess

SRC, DST = "node_modules/@fortawesome/fontawesome-free", "resources/public/fontawesome"
FONTS = {"fontawesome.css": None, "solid.css": "fa-solid-900", "brands.css": "fa-brands-400"}

used = set()
for pattern in ("resources/public/fr/**/*.html", "resources/public/en/**/*.html", "resources/public/pl/**/*.html",
                "tools/fragments/*.html", "resources/public/js/*.js"):
    for f in glob.glob(pattern, recursive=True):
        used |= set(re.findall(r"\bfa-([a-z0-9-]+)", open(f, encoding="utf-8").read()))

def code_point(value):
    """The code point, in hexadecimal, of a `--fa` value: `\\f015`, or a character, escaped or not (`\\?`, `A`)."""
    hexa = re.fullmatch(r"\\([0-9a-f]{2,})", value)
    return hexa.group(1) if hexa else format(ord(value[-1]), "x")


def blocks(css):
    """The top-level blocks of `css`, as (prelude, body) pairs: a rule, or an at-rule with its nested rules."""
    found, depth, start, brace = [], 0, 0, 0
    for i, c in enumerate(css):
        if c == "{":
            if depth == 0:
                brace = i
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                found.append((css[start:brace].strip(), css[brace + 1:i]))
                start = i + 1
    return found


def kept(css, cps):
    """The blocks of `css` the pages need, as text; the code points of their icons are added to `cps`.

    A rule is kept when it names no icon class, or one the pages use; a list of icons is cut down to those
    used. A conditional group is kept with the rules of its own that are; an animation is not: the pages use
    none.
    """
    out = []
    for prelude, body in blocks(css):
        if prelude.startswith("@font-face"):
            out.append(prelude + " {" + body + "}")
        elif prelude.startswith("@keyframes"):
            continue
        elif prelude.startswith("@"):
            inner = kept(body, cps)
            if inner:
                out.append(prelude + " {\n" + "\n".join(inner) + "\n}")
        else:
            names = re.findall(r"\.fa-([a-z0-9-]+)", prelude)
            icon = re.fullmatch(r'\s*--fa:\s*"([^"]+)";\s*', body)
            if icon and names:
                names = [n for n in names if n in used]
                if names:
                    cps.add(code_point(icon.group(1)))
                    out.append(",\n".join(".fa-" + n for n in names) + " {" + body + "}")
            elif not names or any(n in used for n in names):
                out.append(prelude + " {" + body + "}")
    return out


def subset_css(name):
    """Writes the CSS `name` with only the rules the pages need; returns the code points of its icons."""
    css = open(f"{SRC}/css/{name}", encoding="utf-8").read()
    licence = re.match(r"\s*/\*!.*?\*/", css, re.S).group(0).strip()
    cps = set()
    rules = kept(re.sub(r"/\*.*?\*/", "", css, flags=re.S), cps)
    text = licence + "\n/* Subset by tools/fa_subset.py */\n" + "\n".join(rules) + "\n"
    # a font that comes after the first display never replaces the one shown (socle:REQ-AFF-014): the pages preload it
    text = text.replace("font-display: block", "font-display: optional")
    open(f"{DST}/css/{name}", "w", encoding="utf-8").write(text)
    return cps


all_cps = set()
for css_name in FONTS:
    all_cps |= subset_css(css_name)
unicodes = ",".join("U+" + c for c in sorted(all_cps))
for font in filter(None, FONTS.values()):
    subprocess.run(["pyftsubset", f"{SRC}/webfonts/{font}.woff2", f"--unicodes={unicodes}", "--flavor=woff2",
                    f"--output-file={DST}/webfonts/{font}.woff2", "--layout-features=*", "--no-hinting"],
                   check=True)
print(len(all_cps), "icons kept")
