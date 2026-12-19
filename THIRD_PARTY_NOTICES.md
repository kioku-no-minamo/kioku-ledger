# Third-party notices

Minamo Ledger itself is licensed under the [MIT License](LICENSE) —
Copyright (c) 2026 kioku-no-minamo (記憶の水面).

The application bundles the following third-party assets. Their licenses remain
in effect; nothing in the MIT license overrides them.

| Component | Used in | Upstream | License | Local license |
| --- | --- | --- | --- | --- |
| **Roboto** (Regular / Medium / Bold) | `res/font/roboto_regular.ttf`, `roboto_medium.ttf`, `roboto_bold.ttf` | [googlefonts/roboto](https://github.com/googlefonts/roboto) | Apache License 2.0 | [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt) · [Roboto-LICENSE.txt](Roboto-LICENSE.txt) |
| **Material Symbols Rounded** | all `res/drawable/cat_*.xml`, `ui_*.xml`, `ic_*.xml` except brand / launcher marks | [google/material-design-icons](https://github.com/google/material-design-icons) | Apache License 2.0 | [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt) |
| **Noto Sans SC / Noto Sans JP** | `res/font/noto_sc_*.ttf`, `noto_jp_*.otf` | [notofonts/noto-cjk](https://github.com/notofonts/noto-cjk) · [google/fonts](https://github.com/google/fonts) | SIL Open Font License 1.1 | [licenses/OFL-1.1.txt](licenses/OFL-1.1.txt) |

## Modifications and attribution notes

- **Material Symbols Rounded.** The upstream SVG paths are converted into Android
  vector drawables by [`tools/fetch_material_icons.py`](tools/fetch_material_icons.py):
  the 960-unit coordinate space is translated into an Android viewport, the
  Rounded style is used at weight 500, and selected assets use `FILL=1` and/or
  `_fill` variants. Only the subset of symbols actually used by the app is
  bundled. Copyright Google LLC; Apache-2.0.
- **Roboto.** Unmodified font files from the Android/Google Fonts distribution;
  Apache-2.0. The full Apache 2.0 text is in `licenses/Apache-2.0.txt` (the
  original `Roboto-LICENSE.txt` is kept for continuity).
- **Noto Sans SC / Noto Sans JP.** Subset to the glyphs needed by the app's
  Chinese / Japanese UI by [`tools/subset_cjk_font.py`](tools/subset_cjk_font.py)
  where applicable; subsetting is a modification permitted by the OFL as long
  as the reserved font name is not used for the modified font (the local files
  are named `noto_*` asset identifiers only). Copyright 2014–2021 Adobe
  (http://www.adobe.com/), with Reserved Font Name "Source"; Noto is a
  trademark of Google LLC. Licensed under SIL OFL 1.1.
- **Brand marks.** `ic_launcher_foreground.xml`, `ic_launcher_background.xml`,
  `ic_launcher_monochrome.xml` and `brand_minamo_mark.xml` ("Minamo Drop · 一滴 ·
  二重波") are original works for Minamo Ledger / kioku-no-minamo and are covered
  by the project's MIT license.
- **No other third-party code or libraries are bundled.** The app has no Gradle
  dependencies; Android framework classes are used under the Android SDK terms.

If you redistribute a modified build, keep this file and the `licenses/`
directory with the project and retain the upstream notices above.
