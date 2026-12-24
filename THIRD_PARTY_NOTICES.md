# Third-party notices

Kioku Ledger itself is licensed under the [MIT License](LICENSE) —
Copyright (c) 2026 kioku-no-minamo (記憶の水面).

The application bundles the following third-party assets. Their licenses remain
in effect; nothing in the MIT license overrides them.

| Component | Used in | Upstream | License | Local license |
| --- | --- | --- | --- | --- |
| **Roboto** (Regular / Medium / Bold) | `res/font/roboto_regular.ttf`, `roboto_medium.ttf`, `roboto_bold.ttf` | [googlefonts/roboto](https://github.com/googlefonts/roboto) | Apache License 2.0 | [legal/Apache-2.0.txt](legal/Apache-2.0.txt) |
| **Material Symbols Rounded** | all `res/drawable/cat_*.xml`, `ui_*.xml`, `ic_*.xml` except brand / launcher marks | [google/material-design-icons](https://github.com/google/material-design-icons) | Apache License 2.0 | [legal/Apache-2.0.txt](legal/Apache-2.0.txt) |
| **Noto Sans SC / Noto Sans JP** | `res/font/noto_sc_*.ttf`, `noto_jp_*.otf` | [notofonts/noto-cjk](https://github.com/notofonts/noto-cjk) · [google/fonts](https://github.com/google/fonts) | SIL Open Font License 1.1 | [legal/OFL-1.1.txt](legal/OFL-1.1.txt) |
| **Noto Serif JP** (Medium subset: 記憶の水面) | `res/font/kioku_mincho.ttf` | [google/fonts/ofl/notoserifjp](https://github.com/google/fonts/tree/main/ofl/notoserifjp) · [notofonts/noto-cjk](https://github.com/notofonts/noto-cjk) | SIL Open Font License 1.1 | [legal/NotoSerifJP-OFL.txt](legal/NotoSerifJP-OFL.txt) |
| **Kanjidic2 (EDRDG) reading data** | `app/src/main/assets/dim_ja.tsv` | [edrdg.org/kanjidic](https://www.edrdg.org/kanjidic/kanjidic2.xml.gz) | CC BY-SA 4.0 | [docs/READING_TABLES.md](docs/READING_TABLES.md) · [legal/CC-BY-SA-4.0.txt](legal/CC-BY-SA-4.0.txt) |
| **pinyin-data / jieba reading data** | `app/src/main/assets/dim_zh.tsv` | [mozillazg/pinyin-data](https://github.com/mozillazg/pinyin-data) · [fxsjy/jieba](https://github.com/fxsjy/jieba) | MIT | [docs/READING_TABLES.md](docs/READING_TABLES.md) |

## Modifications and attribution notes

- **Material Symbols Rounded.** The upstream SVG paths are converted into Android
  vector drawables by [`tools/fetch_material_icons.py`](tools/fetch_material_icons.py):
  the 960-unit coordinate space is translated into an Android viewport, the
  Rounded style is used at weight 500, and selected assets use `FILL=1` and/or
  `_fill` variants. Only the subset of symbols actually used by the app is
  bundled. Copyright Google LLC; Apache-2.0.
- **Roboto.** Unmodified font files from the Android/Google Fonts distribution;
  Apache-2.0. The full Apache 2.0 text is in `legal/Apache-2.0.txt`.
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
- **Noto Serif JP (Kioku Mincho subset).** The variable Noto Serif JP font is
  instantiated at weight 500 (Medium), subset to only five glyphs
  `記 憶 の 水 面`, and renamed **Kioku Mincho** by
  [`tools/subset_kioku_mincho.py`](tools/subset_kioku_mincho.py); this is a
  modified version permitted by the OFL (the upstream family name is not
  reused for the modified subset). Used only for the Japanese brand credit
  "記憶の水面" in About. Copyright 2012 Google Inc. All Rights Reserved /
  © 2017–2024 Adobe (http://www.adobe.com/); Noto is a trademark of Google
  LLC. Licensed under SIL OFL 1.1; upstream license text in
  [legal/NotoSerifJP-OFL.txt](legal/NotoSerifJP-OFL.txt).
- **Brand marks.** `ic_launcher_foreground.xml`, `ic_launcher_background.xml`,
  `ic_launcher_monochrome.xml` and `brand_kioku_mark.xml` ("Kioku Drop · 一滴 ·
  二重波") are original works for Kioku Ledger / kioku-no-minamo and are covered
  by the project's MIT license.
- **Offline reading tables.** `dim_ja.tsv` is derived from Kanjidic2
  (database_version 2026-353) and is distributed under CC BY-SA 4.0:
  **Kanjidic2 © Electronic Dictionary Research and Development Group (EDRDG),
  used under CC BY-SA 4.0.** `dim_zh.tsv` is derived from pinyin-data
  (`kMandarin_8105.txt`, `kHanyuPinyin.txt`) and jieba frequency data, both MIT.
  Exact versions, hashes, transformations and query-algorithm notes are in
  [docs/READING_TABLES.md](docs/READING_TABLES.md); the upstream data files are not
  committed. The full CC BY-SA 4.0 text is in
  [legal/CC-BY-SA-4.0.txt](legal/CC-BY-SA-4.0.txt).
- **No other third-party code or libraries are bundled.** The app has no Gradle
  dependencies; Android framework classes are used under the Android SDK terms.

The project's own code is MIT-licensed via the root [`LICENSE`](LICENSE).
`legal/` holds the complete third-party texts only; it is not an alternative
license for Kioku Ledger. If you redistribute a modified build, keep this file
and the `legal/` directory with the project and retain the upstream notices above.
