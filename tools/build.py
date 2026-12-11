#!/usr/bin/env python3
"""Check every recipe in docs/recipes and bundle them for the app.

Run after adding or changing a recipe:
    python3 tools/build.py

Writes:
    docs/recipes/all.json   the app downloads this to pick up new recipes
    docs/recipes/bundle.js  the same data, loaded directly by index.html (works offline and inside the Android app)
"""
import hashlib
import json
import re
import sys
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RECIPES = ROOT / "docs" / "recipes"
APP_INFO = ROOT / "tools" / "app.json"
SKIP = {"all.json"}
UNITS = {"g", "ml", "tsp", "tbsp", "pc", "taste"}
ICONS = {"check", "sun", "box", "flame", "drop", "leaf", "info", "bell"}
# What an ingredient can contain. Diets and allergies in the app are built from these.
TAGS = {"meat", "fish", "egg", "dairy", "honey", "onion", "garlic", "root", "peanut", "nuts", "soy", "gluten", "sesame", "yeast", "shellfish", "mustard", "celery", "coconut"}
DIETS = {"vegetarian", "eggetarian", "nonveg", "vegan", "jain"}
SWAP_FIELDS = {"name", "short", "note", "amount", "unit", "cup", "tsp", "tbsp", "protein", "contains", "whole", "skip"}
FIREBASE = ROOT / "tools" / "firebase.json"
IMAGES = RECIPES / "images"
IMAGE_EXT = (".jpg", ".jpeg", ".png", ".webp", ".svg")
MAX_IMAGE = 400 * 1024

errors = []


def err(recipe, msg):
    errors.append(f"{recipe}: {msg}")


def walk(value, path=""):
    """Yield (path, value) for every nested value."""
    yield path, value
    if isinstance(value, dict):
        for k, v in value.items():
            yield from walk(v, f"{path}.{k}")
    elif isinstance(value, list):
        for i, v in enumerate(value):
            yield from walk(v, f"{path}[{i}]")


def check(r, fname):
    rid = r.get("id", fname)
    for key in ("id", "num", "rev", "title", "category", "desc", "yield", "steps"):
        if key not in r:
            err(rid, f"missing '{key}'")
    if r.get("id") and fname != r["id"] + ".json":
        err(rid, f"file name should be {r['id']}.json")

    options = {o["id"]: [c["id"] for c in o["choices"]] for o in r.get("options", [])}
    for o in r.get("options", []):
        if o.get("default") and o["default"] not in options[o["id"]]:
            err(rid, f"option {o['id']} default '{o['default']}' is not a choice")
    ing_keys = [i["key"] for i in r.get("ingredients", [])]
    if len(ing_keys) != len(set(ing_keys)):
        err(rid, "duplicate ingredient keys")
    for i in r.get("ingredients", []):
        k = i.get("key")
        if i.get("unit") not in UNITS:
            err(rid, f"ingredient {k} has unknown unit {i.get('unit')}")
        for t in i.get("contains", []):
            if t not in TAGS:
                err(rid, f"ingredient {k}: unknown tag '{t}' in contains (use one of {sorted(TAGS)})")
        for t, alts in i.get("swap", {}).items():
            if t not in TAGS:
                err(rid, f"ingredient {k}: swap key '{t}' is not a tag")
            if t not in i.get("contains", []):
                err(rid, f"ingredient {k}: swap for '{t}' but the ingredient doesn't contain it")
            for a in alts if isinstance(alts, list) else [alts]:
                bad = set(a) - SWAP_FIELDS
                if bad:
                    err(rid, f"ingredient {k}: swap has unknown fields {sorted(bad)}")
                if a.get("unit") and a["unit"] not in UNITS:
                    err(rid, f"ingredient {k}: swap has unknown unit {a['unit']}")
                for tt in a.get("contains", []):
                    if tt not in TAGS:
                        err(rid, f"ingredient {k}: swap contains unknown tag '{tt}'")
    var_names = set(r.get("vars", {}))
    step_ids = [s.get("id") for s in r.get("steps", [])]
    if len(step_ids) != len(set(step_ids)) or None in step_ids:
        err(rid, "every step needs a unique id")
    if len(step_ids) > 24:
        err(rid, "at most 24 steps")
    for s in r.get("steps", []):
        if len(s.get("alerts", [])) > 3:
            err(rid, f"step {s['id']}: at most 3 alerts")
        if not s.get("timer") and not s.get("est"):
            err(rid, f"step {s['id']}: needs 'timer' or 'est' (seconds)")
    for t in r.get("tips", []):
        if t.get("icon") and t["icon"] not in ICONS:
            err(rid, f"tip '{t['title']}' has unknown icon {t['icon']}")

    for path, v in walk(r):
        if isinstance(v, dict) and "by" in v:
            opt = v["by"]
            if opt not in options:
                err(rid, f"{path}: 'by' names unknown option '{opt}'")
                continue
            missing = [c for c in options[opt] if c not in v]
            extra = [k for k in v if k != "by" and k not in options[opt]]
            if missing:
                err(rid, f"{path}: no value for {missing}")
            if extra:
                err(rid, f"{path}: unknown choices {extra}")
        if isinstance(v, dict) and "when" in v:
            for k, val in v["when"].items():
                if k in ("nMin", "nMax"):
                    continue
                if k in ("avoids", "allows", "diet"):
                    allowed = DIETS if k == "diet" else TAGS
                    for c in val if isinstance(val, list) else [val]:
                        if c not in allowed:
                            err(rid, f"{path}.when.{k}: unknown value '{c}'")
                    continue
                if k not in options:
                    err(rid, f"{path}.when: unknown option '{k}'")
                    continue
                for c in val if isinstance(val, list) else [val]:
                    if c not in options[k]:
                        err(rid, f"{path}.when: '{c}' is not a choice of {k}")
        if isinstance(v, str):
            for m in re.findall(r"\{amt:([^}]+)\}", v):
                if m not in ing_keys:
                    err(rid, f"{path}: {{amt:{m}}} has no matching ingredient")
            for m in re.findall(r"\{nm:([^}]+)\}", v):
                if m not in ing_keys:
                    err(rid, f"{path}: {{nm:{m}}} has no matching ingredient")
            for m in re.findall(r"\{var:([^}]+)\}", v):
                if m not in var_names:
                    err(rid, f"{path}: {{var:{m}}} is not defined in vars")


def stamp_build():
    """Writes a short content hash into index.html (APP_BUILD). Web apps compare it to the live page to offer a reload."""
    page = ROOT / "docs" / "index.html"
    text = page.read_text(encoding="utf-8")
    pat = re.compile(r'var APP_BUILD = "[a-z0-9]*";')
    digest = hashlib.sha1(pat.sub('var APP_BUILD = "";', text).encode("utf-8")).hexdigest()[:8]
    new = pat.sub('var APP_BUILD = "%s";' % digest, text)
    if new != text:
        page.write_text(new, encoding="utf-8")


def attach_image(r, fname):
    """Sets r['image'] to a file in docs/recipes/images. An 'image' field wins; otherwise images/<id>.jpg (or png, webp, svg) is picked up."""
    rid = r.get("id", fname)
    name = r.get("image")
    if name:
        if not re.fullmatch(r"[\w.-]+", name) or not name.lower().endswith(IMAGE_EXT):
            err(rid, f"image '{name}' must be a file name in docs/recipes/images ending in {', '.join(IMAGE_EXT)}")
            return
        if not (IMAGES / name).exists():
            err(rid, f"image '{name}' is not in docs/recipes/images")
            return
    else:
        for ext in IMAGE_EXT:
            if (IMAGES / (rid + ext)).exists():
                name = rid + ext
                break
    if name:
        size = (IMAGES / name).stat().st_size
        if size > MAX_IMAGE:
            err(rid, f"image {name} is {size // 1024} KB; keep it under {MAX_IMAGE // 1024} KB (about 1000 px wide is plenty)")
        r["image"] = name


def main():
    recipes = []
    for f in sorted(RECIPES.glob("*.json")):
        if f.name in SKIP:
            continue
        try:
            r = json.loads(f.read_text(encoding="utf-8"))
        except json.JSONDecodeError as e:
            err(f.name, f"invalid JSON: {e}")
            continue
        check(r, f.name)
        attach_image(r, f.name)
        recipes.append(r)
    ids = [r.get("id") for r in recipes]
    nums = [r.get("num") for r in recipes]
    if len(ids) != len(set(ids)):
        errors.append("two recipes share an id")
    if len(nums) != len(set(nums)):
        errors.append("two recipes share a num")
    if errors:
        print("Problems found:\n  " + "\n  ".join(errors))
        sys.exit(1)

    stamp_build()
    recipes.sort(key=lambda r: r["num"])
    now = datetime.now(timezone.utc)
    data = {
        "version": int(now.strftime("%Y%m%d%H%M")),
        "updated": now.strftime("%Y-%m-%d"),
        "app": json.loads(APP_INFO.read_text(encoding="utf-8")),
        "firebase": json.loads(FIREBASE.read_text(encoding="utf-8")) if FIREBASE.exists() else {},
        "recipes": recipes,
    }
    text = json.dumps(data, ensure_ascii=False, separators=(",", ":"))
    (RECIPES / "all.json").write_text(text, encoding="utf-8")
    (ROOT / "docs" / "recipes" / "bundle.js").write_text("window.LOAF_DATA=" + text + ";\n", encoding="utf-8")
    print(f"OK: {len(recipes)} recipes, version {data['version']}")


if __name__ == "__main__":
    main()
