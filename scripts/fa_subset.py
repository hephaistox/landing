#!/usr/bin/env python3
"""Font Awesome cut down to the icons the pages use (REQ-SOB-004).

The full Font Awesome Free 6.7.2 lives in assets/fontawesome/, outside what the site serves. This script
keeps, in resources/public/fontawesome/, only the CSS rules and the glyphs of the icons that a page, a
fragment or a script of resources/public names (`fa-<icon>`), as woff2 only.

Run it after adding or removing an icon:  pip install fonttools brotli && python3 scripts/fa_subset.py
"""
import glob
import re
import subprocess

SRC, DST = "assets/fontawesome", "resources/public/fontawesome"
FONTS = {"fontawesome.css": None, "solid.css": "fa-solid-900", "brands.css": "fa-brands-400"}

used = set()
for pattern in ("resources/public/fr/**/*.html", "resources/public/en/**/*.html",
                "resources/fragments/*.html", "resources/public/js/*.js"):
    for f in glob.glob(pattern, recursive=True):
        used |= set(re.findall(r"\bfa-([a-z0-9-]+)", open(f, encoding="utf-8").read()))

ICON = re.compile(r"(\.fa-[a-z0-9-]+\s*,?\s*)+")


def subset_css(name):
    """The CSS `name` with only the icon rules of used icons; their code points."""
    css = open(f"{SRC}/css/{name}", encoding="utf-8").read()
    rules = list(re.finditer(r"([^{}]+)\{([^{}]*)\}", css))
    out, cps = [css[: rules[0].start()].strip() + "\n/* Subset by scripts/fa_subset.py */\n"], set()
    for m in rules:
        sel, body = m.group(1).strip(), m.group(2)
        if "--fa:" in body and ICON.fullmatch(sel):
            names = [n for n in re.findall(r"\.fa-([a-z0-9-]+)", sel) if n in used]
            if names:
                cps.add(re.search(r'--fa:\s*"\\([0-9a-f]+)"', body).group(1))
                out.append(",\n".join(".fa-" + n for n in names) + " {" + body + "}\n")
        else:
            names = re.findall(r"\.fa-([a-z0-9-]+)", sel)
            if not names or any(n in used for n in names) or re.search(r"@|:root|\.fa\b|\.fa[srb]\b", sel):
                out.append(sel + " {" + body + "}\n")
    text = "\n".join(out)
    # woff2 only: every browser the site supports reads it
    text = re.sub(r'(src: url\("\.\./webfonts/[^"]+\.woff2"\) format\("woff2"\)), url\("[^"]+\.ttf"\) format\("truetype"\);',
                  r"\1;", text)
    # a font that comes after the first display never replaces the one shown (REQ-AFF-014): the pages preload it
    text = text.replace("font-display: block", "font-display: optional")
    open(f"{DST}/css/{name}", "w", encoding="utf-8").write(text)
    return cps


all_cps = set()
for css_name in FONTS:
    all_cps |= subset_css(css_name)
unicodes = ",".join("U+" + c for c in sorted(all_cps))
for font in filter(None, FONTS.values()):
    subprocess.run(["pyftsubset", f"{SRC}/webfonts/{font}.ttf", f"--unicodes={unicodes}", "--flavor=woff2",
                    f"--output-file={DST}/webfonts/{font}.woff2", "--layout-features=*", "--no-hinting"],
                   check=True)
print(len(all_cps), "icons kept")
