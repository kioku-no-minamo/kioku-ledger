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
| **Noto Serif JP** (Medium subset: 記憶の水面) | `res/font/minamo_mincho.ttf` | [google/fonts/ofl/notoserifjp](https://github.com/google/fonts/tree/main/ofl/notoserifjp) · [notofonts/noto-cjk](https://github.com/notofonts/noto-cjk) | SIL Open Font License 1.1 | [licenses/NotoSerifJP-OFL.txt](licenses/NotoSerifJP-OFL.txt) |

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
  are named `noto_*` asset identifiers only). The 3.90 SC subsets add 30 modern
  characters missing from GB2312 level-1 (e.g. 哔哩哔哩, 咖喱, 嗨, 嗲, 栀栀, 螺蛳粉,
  馄饨, 馍, 鲲, 鳕, 啰, ー, 阈) so real notes and UI strings do not fall back to
  the device's system CJK font. Copyright 2014–2021 Adobe
  (http://www.adobe.com/), with Reserved Font Name "Source"; Noto is a
  trademark of Google LLC. Licensed under SIL OFL 1.1.
- **Noto Serif JP (Minamo Mincho subset).** The variable Noto Serif JP font is
  instantiated at weight 500 (Medium), subset to only five glyphs
  `記 憶 の 水 面`, and renamed **Minamo Mincho** by
  [`tools/subset_minamo_mincho.py`](tools/subset_minamo_mincho.py); this is a
  modified version permitted by the OFL (the upstream family name is not
  reused for the modified subset). Used only for the Japanese brand credit
  "記憶の水面" in About. Copyright 2012 Google Inc. All Rights Reserved /
  © 2017–2024 Adobe (http://www.adobe.com/); Noto is a trademark of Google
  LLC. Licensed under SIL OFL 1.1; upstream license text in
  [licenses/NotoSerifJP-OFL.txt](licenses/NotoSerifJP-OFL.txt).
- **Brand marks.** `ic_launcher_foreground.xml`, `ic_launcher_background.xml`,
  `ic_launcher_monochrome.xml` and `brand_minamo_mark.xml` ("Minamo Drop · 一滴 ·
  二重波") are original works for Minamo Ledger / kioku-no-minamo and are covered
  by the project's MIT license.
- **No other third-party code or libraries are bundled.** The app has no Gradle
  dependencies; Android framework classes are used under the Android SDK terms.

If you redistribute a modified build, keep this file and the `licenses/`
directory with the project and retain the upstream notices above.
