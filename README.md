**English** | [简体中文](README.zh.md) | [日本語](README.ja.md) | [Español](README.es.md) | [Latina](README.la.md)

# Kioku Ledger · 記憶の水面

Kioku Ledger is a local-first, **strict double-entry** Android ledger. The UI is
written in Kotlin with hand-crafted Views — **no Gradle, no AndroidX, no Compose** —
and the whole app is built by a small, transparent `build.sh` / `build.ps1` pipeline.

- Tested on: OnePlus 15T (PLZ110) / Android 16
- Android 8.0+ (`minSdk 26`, `targetSdk 36`) · package `com.kiokunominamo.ledger`
- Every voucher is balanced; the ledger, reports, imports and CSV exports share one
  accounting model
- Offline by default: network access is used only when you explicitly configure WebDAV sync or fetch exchange rates
- Chinese / English / Japanese / Spanish UI (plus a Latin easter egg), custom M3 Expressive design system

![minSdk](https://img.shields.io/badge/minSdk-26-3DDC84)
![targetSdk](https://img.shields.io/badge/targetSdk-36-3DDC84)
![kotlin](https://img.shields.io/badge/kotlin-2.x-7F52FF)
![version](https://img.shields.io/badge/latest%20tag-3.95-6750A4)
![license](https://img.shields.io/badge/license-MIT-2EA44F)

> **Current `main`** includes the unreleased schema 18 credit-card model, WebDAV
> first-sync fixes, predictive-back support, complete Spanish UI, experimental
> offline AI bill import and refreshed multilingual documentation. The latest tagged release is **v3.95**
> (versionCode 109, schema 17). See [CHANGELOG.md](CHANGELOG.md).

## Features

| Capability | What it does |
| :--- | :--- |
| Double-entry bookkeeping | Expense, income, transfer, opening balance, refund and fee vouchers; strict balance validation and an append-only reversing entry for deletes |
| Accounts & categories | Flat / credit-card / receivable / payable / other account groups, custom category tree with one level of subcategories, reorder and hide, per-account currency |
| Credit cards (schema 18, unreleased) | `Credit card` is a payment-tool group with a fixed credit direction; the statement side is derived from each account's balance — debt is a liability, overpayment is an asset |
| Split vouchers | Split a simple form into multiple legs; per-leg account, amount, debit/credit, currency and rate; live balance check. Back from a split returns to the original single-leg draft |
| Home & calendar | Monthly spending hero, income, balance, category budgets, expandable month calendar with daily net amounts, day selection and recent vouchers |
| Search & filters | Dedicated search page: notes (including discount / refund notes) plus repeatable AND conditions for date, type, account, category, project, merchant, tags and amount; results span every month and can open any voucher |
| Statistics | Month / week / year / custom range; charts for categories, trend, Sankey, Chord, Heatmap and Radial Bar; every chart and legend drills down to the matching vouchers |
| Reports | Net assets, trial balance, accounting equation checks, balances by account type and currency, full voucher stream and recycle bin |
| Budgets & recurring | Per-category monthly budgets; monthly / weekly / bi-weekly / yearly / workday rules (CN holidays), pause, installment count and catch-up posting |
| Import & export | Lossless Kioku CSV bundle (`.zip`), Sprouts-compatible CSV, Alipay CSV and WeChat XLSX with editable preview, account mapping, dedupe and a pre-import backup |
| AI bill import (experimental) | Copy a context-aware prompt to an external model, then bring its JSON back by share, clipboard or `.json` / `.txt` file. Strict per-row validation and preview: valid rows can be adjusted and import in one transaction; rejected rows show their reasons and open `New record` prefilled with the legal fields. v1 is base-currency only and never creates entities automatically |
| Backups & WebDAV | Local snapshots with preview / restore; whole-file JSON WebDAV sync with 90-day tombstones, retryable MKCOL parent creation and no blind overwrite of incompatible remote data |
| Appearance | Seven theme seeds, Material You dynamic colour, Light / Dark / Follow-system modes and AMOLED dark surfaces; device-local preferences |
| Home-screen widget | 3×2 monthly spending + budget progress widget following theme, colour mode and app language |
| Android navigation | Predictive back (`OnBackInvokedDispatcher`) plus a shared policy: sheets → dialogs → built-in keypad → split-to-single → editor → secondary pane/page → Home → exit |
| Design & accessibility | Forced M3 Expressive design system, spring motion, large touch targets, content descriptions for primary controls, scalable fonts |
| Localisation | 简体中文 / English / 日本語 / Español and a Latina easter egg; follows the system language or can be chosen in Settings |

## Quick start

```bash
git clone --recurse-submodules https://github.com/kioku-no-minamo/kioku-ledger.git
cd kioku-ledger

./build.ps1       # Windows
# or
./build.sh        # Termux / Android device

adb install -r KiokuLedger-3.95.apk
```

The design core lives in the [kioku-design](https://github.com/kioku-no-minamo/kioku-design)
submodule (`shared/`, currently v0.1.1). A fresh clone must include it; an existing
clone can run `git submodule update --init --recursive`.

Build toolchains, test commands and Termux notes are in [docs/BUILDING.md](docs/BUILDING.md).
There are no third-party runtime libraries and no Gradle downloads.

## Documentation

The full index is [docs/README.md](docs/README.md). The core documents are currently
written in Simplified Chinese.

| Document | Contents |
| :--- | :--- |
| [docs/HANDOFF.md](docs/HANDOFF.md) | Current engineering state, architecture, accounting invariants, module map and pitfalls |
| [docs/BUILDING.md](docs/BUILDING.md) | Windows / Termux builds, toolchain requirements, APK signing, tests and device deployment |
| [docs/DATA_AND_PRIVACY.md](docs/DATA_AND_PRIVACY.md) | Schema 18, credit-card model, double-entry rules, import / export, WebDAV, privacy and limitations |
| [docs/AI_IMPORT.md](docs/AI_IMPORT.md) | Experimental offline AI bill import: prompt builder, strict JSON protocol, per-row validation, preview, manual prefill and limits |
| [docs/READING_TABLES.md](docs/READING_TABLES.md) | Offline pinyin / romaji reading tables used by dimension search, with sources and licences |
| [CHANGELOG.md](CHANGELOG.md) | Release history and the unreleased schema 18 / WebDAV / back-key / Spanish work |
| [shared/docs/M3E_NOTES.md](shared/docs/M3E_NOTES.md) | The shared M3 Expressive design specification |
| [shared/docs/COPY_STYLE.md](shared/docs/COPY_STYLE.md) | UI copywriting style |

## Project layout

```text
kioku-ledger/
├── README*.md                 English index + 中文 / 日本語 / Español / Latina translations
├── LICENSE                    MIT — applies to Kioku Ledger's own code
├── legal/                     Third-party licence texts only (Apache-2.0, OFL-1.1)
├── THIRD_PARTY_NOTICES.md     Component-level attribution and modifications
├── CHANGELOG.md               Complete release history
├── build.sh / build.ps1       Gradle-free APK build
├── deploy.ps1                 Local build / install / launch helper
├── shared/                    git submodule → kioku-design v0.1.1 (pure Kotlin design core + docs)
├── docs/                      Current handbook, build guide, data/privacy notes, reading tables
├── tools/                     Pure-JVM tests, i18n / M3E / font guards, font subsetting, icon fetching, dev WebDAV server
├── preview/                   Kioku Drop launcher-icon previews
├── shots/                     Reference screenshots for recent UI verification
└── app/src/main/
    ├── AndroidManifest.xml
    ├── java/com/kiokunominamo/ledger/   Single-Activity app: MainActivity + view/page classes
    └── res/                             Hand-built M3 resources, fonts, vector icons, widget, notices
```

## Changelog

Recent releases; the complete history and detailed verification notes are in
[CHANGELOG.md](CHANGELOG.md).

| Version | Highlights |
| :--- | :--- |
| main (unreleased) | **Schema 18 credit-card model**, WebDAV first-sync fixes, Android predictive back, **Spanish UI**, multilingual READMEs, docs / licence metadata cleanup |
| 3.95 | Design core extracted to the `kioku-design` submodule; no UI change |
| 3.94 | Appearance page: 7 theme presets, Dynamic Color, Light / Dark / Follow-system, AMOLED dark |
| 3.93 | Renamed Minamo Ledger → Kioku Ledger; internal names, databases and bundle ids updated |
| 3.92 | Lossless Kioku CSV bundle + Sprouts / Alipay / WeChat preview import; schema 17 stable UIDs |
| 3.91 | Stats time ranges and adaptive trends; chart drill-down; matching-voucher page |

## Privacy notice

- Kioku Ledger is **offline by default**; no ads, analytics, telemetry or tracking SDK.
  The only permission in the manifest is `INTERNET`, used only for WebDAV sync you
  configure and exchange-rate fetches you explicitly trigger.
- Your ledger stays in private app storage. WebDAV credentials and preferences are stored
  in the app's private `SharedPreferences`; the WebDAV password is stored in plain text
  on-device (not encrypted), so protect your device and use an app-specific password.
- Local backups and exports are created only on explicit action and stay in the app's
  private file area or the location you choose through the system file picker.
- Sync is whole-file JSON, not end-to-end encrypted. Use an HTTPS WebDAV endpoint.
  On conflicts the newer timestamp wins; export a backup first if both sides changed.

## Development notes

This project was designed by the author and implemented with the help of an AI coding assistant.

- Architecture, accounting rules, decision logic, debugging and release decisions: the author
- Code, tests, documentation and refactoring: AI-assisted, reviewed and verified by the author
- Core navigation, WebDAV sync and credit-card UI have been exercised on a real device (OnePlus 15T / Android 16); automated tests cover the rest

AI is a tool; responsibility stays with the human. The author is responsible for correctness and data safety.

## License

Kioku Ledger's **own code and brand assets** are released under the [MIT License](LICENSE).

Third-party components keep their own licences and are not covered by MIT:

- **Roboto** and **Material Symbols Rounded** — Apache License 2.0
- **Noto Sans SC / Noto Sans JP** and **Noto Serif JP (Kioku Mincho subset)** — SIL Open Font License 1.1
- **Kanjidic2 (EDRDG) reading data** — CC BY-SA 4.0; **pinyin-data / jieba** — MIT, for the offline name-search tables

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [legal/](legal/) for the full
texts and modification notes. `legal/` stores third-party licence texts only; it is not
a repository-level licence. Offline reading tables are documented in
[READING_TABLES.md](docs/READING_TABLES.md) with their upstream licences.

---

*Last updated: 2026-12-24 (main after v3.95)*
