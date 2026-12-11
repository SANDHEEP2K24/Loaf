# Adding a recipe to Loaf

Each recipe is one JSON file in this folder. The file name must match the recipe's `id`, for example `masala-chai.json`.

## Steps

1. Copy the existing recipe that is closest to the new one, such as `masala-chai.json` for a simple recipe.
2. Change `id`, give it the next free `num`, set `added` to today's date, and write the content.
3. Run `python3 tools/build.py` from the repository root. It checks every recipe and rebuilds `all.json` and `bundle.js`. Fix anything it reports.
4. Commit and push to `main`.

GitHub Pages republishes within a minute or two. The web app and the Android app pick up the change the next time they open, and show the new recipe with a **NEW** badge. Nobody needs to reinstall anything.

## Recipe fields

| Field | Meaning |
|---|---|
| `id` | Lower-case words joined by hyphens. Never change it after publishing, because saved progress and favourites use it. |
| `num` | A unique whole number from 1 to 99. Android timer alarms use it, so never reuse one. |
| `rev` | Bump it when you change a published recipe. |
| `title`, `desc`, `kicker` | Name, one-line description, and the small line above the title. |
| `category` | Shown as a filter chip, e.g. Breads, Breakfast, Mains, Drinks, Desserts. |
| `tags` | Extra search words, such as Hindi names. |
| `image` | Optional. A file in `images/` (see below). Left out, `images/<id>.jpg`, `.png`, `.webp` or `.svg` is picked up automatically. |
| `imageAlt` | Optional. A short description of the picture for screen readers. |
| `yield` | `{base, min, max, step, unit:[singular, plural], note}`. Amounts are written for `base` and scale with the stepper. |
| `serving` | `{unit:[singular, plural], perYield}`. Used for "protein per slice" and similar. |
| `options` | Choices such as flour type: `{id, label, default, choices:[{id, name, desc, recommended}]}`. |
| `vars` | Named values that change with an option, such as oven temperature. Use them in text as `{var:temp}`. |
| `ingredients` | See below. |
| `notes` | `[{text, when}]` notes shown under the ingredients. |
| `steps` | See below. Up to 24 steps. |
| `finish` | `{title, text}` shown when cooking is finished. |
| `tips` | `[{icon, title, items:[...], open}]`. Icons: check, sun, box, flame, drop, leaf, info, bell. |

### Pictures

Several recipes can point `image` at the same file (the chicken recipes share illustrations by dish type). To give a recipe its own picture, put one in `docs/recipes/images/` and name it after the recipe, for example `masala-chai.jpg`. Run `python3 tools/build.py`; it finds the file and rejects anything over 400 KB. About 1000 px wide at JPEG quality 80 is plenty, and the picture is shown at 16:10, so keep the dish in the middle.

The Android app bundles the pictures it was built with and downloads the rest from the website the first time they are shown. If a picture can't be loaded, the recipe shows its usual category icon. To change a picture that is already published, save it under a new name and set `image` to it, because phones keep the old copy.

### Values that depend on an option

Any value can be a map that picks by option: `{"by": "flour", "half": 175, "full": 350, "bread": 0}`. The map must list every choice of that option, and maps can be nested.

`when` hides an ingredient, step, note or body line unless it matches, for example `{"flour": ["half", "full"]}` or `{"nMin": 2}`.

### Ingredients

`{key, name, note, amount, unit}`, where `unit` is one of `g`, `ml`, `tsp`, `tbsp`, `pc` or `taste`.

- `cup`: grams per cup. It adds a cup measure next to grams.
- `tsp` / `tbsp`: grams per spoon. It adds a spoon measure next to grams.
- `protein`: grams of protein per 100 g or per 100 ml, or per piece for `pc`.
- `whole: true`: rounds a `pc` amount to whole pieces.

### Steps

`{id, title, body:[...], look, timer, est, range, alerts, repeat, repeatLabel, multiExtra, clearBanners, when}`

- `timer`: seconds for a step with a countdown. `est`: rough seconds for a hands-on step with no timer.
- Text placeholders: `{amt:key}` shows an ingredient amount in bold, `{var:name}` shows a variable, `{n}` shows the quantity, and `{pl:one|many}` picks a singular or plural word. `**bold**` also works.
- `alerts`: up to 3 reminders during a timer, `{key, rem | after, title, text}`. `rem` counts seconds before the end and `after` counts seconds from the start. On Android they also arrive as notifications.
- `repeat: true` shows a repeat button for a timer that runs once per item, such as each roti, and counts how many are done.
- `multiExtra`: seconds added when making more than one.
- `clearBanners`: alert keys to dismiss when this step starts.

Protein figures are estimates from typical values, and the app says so.
