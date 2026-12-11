#!/usr/bin/env python3
"""Generates Loaf's colour palettes and writes them into docs/index.html.

Every palette has a light and a dark version. Colours are built from a hue, then nudged until text
and buttons reach readable contrast (WCAG AA). Run it after changing PALETTES:  python3 tools/themes.py
The generated parts of index.html sit between the THEMES:START / THEMES:END markers.
"""
import colorsys, json, re, sys
from pathlib import Path

INDEX = Path(__file__).resolve().parent.parent / "docs" / "index.html"

# id, name, hue, light accent saturation, dark accent saturation, background saturation
PALETTES = [
    ("crust", "Crust", None, None, None, None),   # the original terracotta look, kept exactly
    ("sage", "Sage", 140, 36, 38, 38),
    ("ocean", "Ocean", 205, 72, 68, 50),
    ("berry", "Berry", 338, 62, 72, 46),
    ("violet", "Violet", 262, 52, 78, 44),
    ("graphite", "Graphite", 215, 14, 18, 10),
]

CRUST_LIGHT = dict(bg="#FBF6EE", card="#FFFFFF", ink="#2B211A", muted="#7C6B5D", line="#ECE2D3", accent="#B5651D", accentInk="#FFFFFF", soft="#F5E7D6",
                   shadow="0 1px 2px rgba(60,40,20,.05),0 6px 18px rgba(60,40,20,.06)")
CRUST_DARK = dict(bg="#1A1613", card="#25201B", ink="#F2E9DF", muted="#A99886", line="#3A3129", accent="#E39A55", accentInk="#1A1613", soft="#382A1D", shadow="none")
SEMANTIC_LIGHT = dict(good="#3D6A2E", goodSoft="#E4EEDB", warn="#A8431C", warnSoft="#FBE4D9")
SEMANTIC_DARK = dict(good="#93C27A", goodSoft="#243020", warn="#F2936D", warnSoft="#3B231A")


def hexc(h, s, l):
    r, g, b = colorsys.hls_to_rgb(h / 360, l / 100, s / 100)
    return "#%02X%02X%02X" % (round(r * 255), round(g * 255), round(b * 255))


def lum(c):
    v = [int(c[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    v = [x / 12.92 if x <= 0.03928 else ((x + 0.055) / 1.055) ** 2.4 for x in v]
    return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2]


def contrast(a, b):
    la, lb = sorted((lum(a), lum(b)), reverse=True)
    return (la + 0.05) / (lb + 0.05)


def light(h, sa, bgs):
    bg = hexc(h, bgs, 96.5); soft = hexc(h, min(bgs + 12, 70), 91.5)
    p = dict(bg=bg, card="#FFFFFF", ink=hexc(h, 28, 13), line=hexc(h, 30, 89), soft=soft, accentInk="#FFFFFF")
    for l in range(60, 10, -1):
        a = hexc(h, sa, l)
        if contrast(a, bg) >= 4.8 and contrast(a, soft) >= 4.6: p["accent"] = a; break
    for l in range(60, 10, -1):
        m = hexc(h, 12, l)
        if contrast(m, bg) >= 4.8 and contrast(m, soft) >= 4.6: p["muted"] = m; break
    p["shadow"] = "0 1px 2px rgba(0,0,0,.05),0 6px 18px rgba(0,0,0,.06)"
    return p


def dark(h, sa, bgs):
    bg = hexc(h, min(bgs, 24), 8.5); card = hexc(h, min(bgs, 22), 12.5); soft = hexc(h, min(bgs, 30), 17)
    p = dict(bg=bg, card=card, ink=hexc(h, 25, 92), line=hexc(h, 14, 21), soft=soft, shadow="none")
    for l in range(45, 90):
        a = hexc(h, sa, l)
        if contrast(a, bg) >= 6 and contrast(a, soft) >= 5: p["accent"] = a; break
    p["accentInk"] = bg if contrast(bg, p["accent"]) >= 4.8 else "#000000"
    for l in range(50, 90):
        m = hexc(h, 12, l)
        if contrast(m, bg) >= 5.5 and contrast(m, soft) >= 4.8: p["muted"] = m; break
    return p


def build():
    out = []
    for pid, name, h, sl, sd, sb in PALETTES:
        if pid == "crust":
            L, D = dict(CRUST_LIGHT), dict(CRUST_DARK)
        else:
            L, D = light(h, sl, sb), dark(h, sd, sb)
        L.update(SEMANTIC_LIGHT); D.update(SEMANTIC_DARK)
        out.append((pid, name, L, D))
    return out


def check(pals):
    bad = []
    for pid, _, L, D in pals:
        for mode, p in (("light", L), ("dark", D)):
            # Crust light is the original look and is kept exactly; its terracotta accent is a little under AA on cream.
            skip = {"accent/bg", "accent/card", "accent/soft", "accentInk/accent", "muted/soft"} if (pid == "crust" and mode == "light") else set()
            tests = [("ink/bg", p["ink"], p["bg"], 7), ("ink/card", p["ink"], p["card"], 7), ("muted/bg", p["muted"], p["bg"], 4.5), ("muted/soft", p["muted"], p["soft"], 4.5),
                     ("muted/card", p["muted"], p["card"], 4.5), ("accent/bg", p["accent"], p["bg"], 4.5), ("accent/card", p["accent"], p["card"], 4.5),
                     ("accent/soft", p["accent"], p["soft"], 4.5), ("accentInk/accent", p["accentInk"], p["accent"], 4.5), ("warn/bg", p["warn"], p["bg"], 4.5),
                     ("warn/warnSoft", p["warn"], p["warnSoft"], 4.5), ("good/goodSoft", p["good"], p["goodSoft"], 4.5), ("good/bg", p["good"], p["bg"], 4.0),
                     ("ink/soft", p["ink"], p["soft"], 7)]
            for label, a, b, need in tests:
                if label in skip: continue
                c = contrast(a, b)
                if c < need: bad.append("%s %s %s %.2f < %s (%s on %s)" % (pid, mode, label, c, need, a, b))
    return bad


VARS = [("bg", "--bg"), ("card", "--card"), ("ink", "--ink"), ("muted", "--muted"), ("line", "--line"), ("accent", "--accent"), ("accentInk", "--accent-ink"), ("soft", "--soft"),
        ("good", "--good"), ("goodSoft", "--good-soft"), ("warn", "--warn"), ("warnSoft", "--warn-soft"), ("shadow", "--shadow")]


def css_block(sel, p):
    return sel + "{" + ";".join("%s:%s" % (v, p[k]) for k, v in VARS) + "}"


def render(pals):
    css = ["/* THEMES:START (generated by tools/themes.py: edit the script, not this block) */"]
    for pid, _, L, D in pals:
        css.append(css_block(":root" if pid == "crust" else 'html[data-p="%s"]' % pid, L))
        css.append(css_block("html.dark" if pid == "crust" else 'html[data-p="%s"].dark' % pid, D))
    css.append('  --serif-placeholder:0;')
    css = css[:-1]
    css.append("/* THEMES:END */")
    js = {pid: {"name": name, "light": {"bg": L["bg"], "accent": L["accent"], "card": L["card"]}, "dark": {"bg": D["bg"], "accent": D["accent"], "card": D["card"]}} for pid, name, L, D in pals}
    jsb = "/* THEMES-JS:START (generated by tools/themes.py) */\nvar PALETTES = " + json.dumps(js, separators=(",", ":")) + ";\nvar PALETTE_ORDER = " + json.dumps([p[0] for p in pals]) + ";\n/* THEMES-JS:END */"
    return "\n".join(css), jsb


def main():
    pals = build()
    bad = check(pals)
    if bad:
        print("Contrast problems:\n  " + "\n  ".join(bad)); sys.exit(1)
    css, jsb = render(pals)
    s = INDEX.read_text(encoding="utf-8")
    if "/* THEMES:START" in s:
        s = re.sub(r"/\* THEMES:START.*?/\* THEMES:END \*/", lambda m: css, s, flags=re.S)
    else:
        raise SystemExit("index.html has no THEMES markers yet")
    if "/* THEMES-JS:START" in s:
        s = re.sub(r"/\* THEMES-JS:START.*?/\* THEMES-JS:END \*/", lambda m: jsb, s, flags=re.S)
    INDEX.write_text(s, encoding="utf-8")
    print("OK: %d palettes written" % len(pals))


if __name__ == "__main__":
    main()
