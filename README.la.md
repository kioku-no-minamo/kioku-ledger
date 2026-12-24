[English](README.md) | [简体中文](README.zh.md) | [日本語](README.ja.md) | [Español](README.es.md) | **Latina**

# Kioku Ledger · 記憶の水面

Kioku Ledger est codex Androidensis qui in instrumento ipso imprimis residet,
**strictae rationis duplicis**. Interfacies usoris in Kotlin scripta est,
conspectibus manu factis — **sine Gradle, sine AndroidX, sine Compose** — et tota
applicatio brevi perspicuaque via aedificandi `build.sh` / `build.ps1`
construitur.

- Probatum in: OnePlus 15T (PLZ110) / Android 16
- Android 8.0+ (`minSdk 26`, `targetSdk 36`) · fasciculus `com.kiokunominamo.ledger`
- Omnis syngrapha aequata est; codex, relationes, importationes et exportationes
  CSV unum eundemque rationis modum sequuntur
- Ex more sine rete: ad rete acceditur solum cum synchronizationem WebDAV ipse
  configuras aut cum cursus permutationis petis
- Interfacies Sinica / Anglica / Iaponica / Hispanica (ac praeterea ovum paschale
  Latinum), systema designationis M3 Expressive proprium

![minSdk](https://img.shields.io/badge/minSdk-26-3DDC84)
![targetSdk](https://img.shields.io/badge/targetSdk-36-3DDC84)
![kotlin](https://img.shields.io/badge/kotlin-2.x-7F52FF)
![version](https://img.shields.io/badge/latest%20tag-3.95-6750A4)
![license](https://img.shields.io/badge/license-MIT-2EA44F)

> **`main` hodiernus** complectitur exemplar chartarum crediticiarum schematis 18
> nondum editum, emendationes primae synchronizationis WebDAV, sustentationem
> regressus praedictivi, interfaciem Hispanicam integram, importationem experimentalem syngrapharum per AI sine rete et documenta multilingua
> renovata. Ultima editio signata est **v3.95** (versionCode 109, schema 17). Vide
> [CHANGELOG.md](CHANGELOG.md).

## Facultates

| Facultas | Quid facit |
| :--- | :--- |
| Ratio duplex | Syngraphae impensae, reditus, translationis, reliqui initialis, restitutionis et mercedis; stricta probatio aequilibrii et, pro deletionibus, syngrapha contraria quae tantum additur |
| Arcae et nomina | Greges arcarum: simplices / chartae crediticiae / debiti accipiendi / debiti solvendi / alii; arbor nominum propria cum uno gradu subnominum, reordinatio et occultatio, moneta cuique arcae propria |
| Chartae crediticiae (schema 18, nondum editae) | `Credit card` est grex instrumenti solutionis cum via crediti fixa; latus eius in relatione ex reliquo cuiusque arcae derivatur — aes alienum est quod debes, bona est quod plus solvitur |
| Syngraphae multipartitae | Formam simplicem in plures partes dividere; pro singulis partibus arca, summa, debitum/creditum, moneta et cursus; probatio aequilibrii continua. Regressus e syngrapha divisa ad pristinum exemplar unipartitum ducit |
| Domus et kalendarium | Summa princeps impensarum mensis, reditus, reliquum, provisa nominum, kalendarium menstruum expandibile cum summis cotidianis nettis, selectio diei et syngraphae recentes |
| Quaestio et filtra | Pagina quaestionis propria: notae (inter quas notae remissionis / restitutionis) et condiciones AND repetibiles pro die, genere, arca, nomine, incepto, mercatore, titulis et summa; eventa omnes menses complectuntur et quamlibet syngrapham aperire sinunt |
| Statistica | Mensis / hebdomas / annus / intervallum proprium; diagrammata pro nominibus, inclinatione, Sankey, Chord, Heatmap et Radial Bar; omne diagramma et legenda ad syngraphas congruentes descendunt |
| Relationes | Bona netta, ratio probativa, probationes aequationis rationum, reliqua per genus arcae et monetam, series plena syngrapharum et corbis |
| Provisa et syngraphae periodicae | Provisa menstrua pro singulis nominibus; regulae menstruae / hebdomadales / singulis duabus hebdomadibus / annuae / dierum operis (feriae Sinenses), intermissio, numerus vicium et scriptura suppletoria |
| Importatio et exportatio | Fasciculus Kioku CSV sine iactura (`.zip`), CSV cum Sprouts congruens, CSV Alipay et XLSX WeChat cum praevia recensione emendabili, adscriptione arcarum, omissione duplicatorum et exemplari ante importationem |
| Importatio syngrapharum per AI (experimentalis) | Praeceptum cum contextu locali electo ad exemplar externum copia, dein JSON eius per communicationem, scrinium aut fasciculum `.json` / `.txt` refer. Singulae lineae stricte probantur et adumbrantur: lineae validae emendantur et una transactione importantur; invalidae rationem ostendunt et `New record` campis legitimis praecompletam aperiunt. Tantum moneta principalis, nullae res novae automatice creantur |
| Exemplaria et WebDAV | Exemplaria localia cum praevisione / restitutione; synchronizatio WebDAV totius fasciculi JSON cum monumentis deletionum 90 dierum, creatione directorii parentis MKCOL iterabili et sine ulla caeca supercriptione datorum in servo exstantium non congruentium |
| Facies | Septem semina thematis, color dynamicus Material You, modi Lux / Tenebrae / Systema sequi et superficies obscurae AMOLED; praeferentiae in ipso instrumento positae |
| Widget paginae primae | Widget 3×2 impensarum menstruarum + progressus provisi, quod thema, modum coloris et linguam applicationis sequitur |
| Navigatio Androidensis | Regressus praedictivus (`OnBackInvokedDispatcher`) et regula communis: schedae → dialogi → claviatura interna → a syngrapha divisa ad unam partem → editor → pars / pagina secundaria → Domus → exitus |
| Forma et accessibilitas | Systema designationis M3 Expressive coactum, motus elasticus, scopi tactus magni, descriptiones contenti pro primariis moderaminibus, fontes scalabiles |
| Localizatio | 简体中文 / English / 日本語 / Español et ovum paschale Latinum; linguam systematis sequitur aut in Optionibus eligi potest |

## Initium breve

```bash
git clone --recurse-submodules https://github.com/kioku-no-minamo/kioku-ledger.git
cd kioku-ledger

./build.ps1       # Windows
# or
./build.sh        # Termux / Android device

adb install -r KiokuLedger-3.95.apk
```

Nucleus designationis in submodulo [kioku-design](https://github.com/kioku-no-minamo/kioku-design)
situs est (`shared/`, nunc v0.1.1). Recens clonatio eum continere debet; clonatio
iam facta `git submodule update --init --recursive` agere potest.

Catenae instrumentorum aedificandi, mandata probationum et notae de Termux in
[docs/BUILDING.md](docs/BUILDING.md) inveniuntur. Nullae bibliothecae externae in
tempore executionis adhibentur, neque Gradle quicquam de rete arcessit.

## Documenta

Index plenus est [docs/README.md](docs/README.md). Documenta praecipua nunc lingua
Sinica simplici scripta sunt.

| Documentum | Contenta |
| :--- | :--- |
| [docs/HANDOFF.md](docs/HANDOFF.md) | Status ingeniarius hodiernus, architectura, conditiones invariabiles rationum, tabula modulorum et errores cavendi |
| [docs/BUILDING.md](docs/BUILDING.md) | Aedificationes Windows / Termux, necessitates catenae instrumentorum, signatio APK, probationes et instauratio in instrumentum |
| [docs/DATA_AND_PRIVACY.md](docs/DATA_AND_PRIVACY.md) | Schema 18, exemplar chartarum crediticiarum, regulae rationis duplicis, importatio / exportatio, WebDAV, secretum et limites |
| [docs/AI_IMPORT.md](docs/AI_IMPORT.md) | Importatio experimentalis syngrapharum per AI sine rete: praeceptum, protocollum JSON strictum, probatio singularum linearum, adumbratio, supplementum manuale et limites |
| [docs/READING_TABLES.md](docs/READING_TABLES.md) | Tabulae lectionis pinyin / romaji sine rete ad quaestionem dimensionum adhibitae, cum fontibus et licentiis |
| [CHANGELOG.md](CHANGELOG.md) | Historia editionum et opera nondum edita de schema 18 / WebDAV / clave regressus / lingua Hispanica |
| [shared/docs/M3E_NOTES.md](shared/docs/M3E_NOTES.md) | Norma designationis M3 Expressive communis |
| [shared/docs/COPY_STYLE.md](shared/docs/COPY_STYLE.md) | Ratio scribendi textus interfaciei usoris |

## Structura operis

```text
kioku-ledger/
├── README*.md                 Index Anglicus + versiones 中文 / 日本語 / Español / Latina
├── LICENSE                    MIT — ad programma proprium Kioku Ledger pertinet
├── legal/                     Solum textus licentiarum externarum (Apache-2.0, OFL-1.1)
├── THIRD_PARTY_NOTICES.md     Attributiones et modificationes pro singulis componentibus
├── CHANGELOG.md               Historia editionum plena
├── build.sh / build.ps1       Aedificatio APK sine Gradle
├── deploy.ps1                 Auxiliator localis aedificandi / instaurandi / aperiendi
├── shared/                    submodulum git → kioku-design v0.1.1 (nucleus designationis Kotlin purus + documenta)
├── docs/                      Enchiridion hodiernum, manuale aedificandi, notae de datis / secreto, tabulae lectionis
├── tools/                     Probationes JVM purae, custodes i18n / M3E / fontium, sectio fontium, arcessitio iconum, servitor WebDAV ad evolutionem
├── preview/                   Praevisiones iconum launcheris Kioku Drop
├── shots/                     Imagines ad exemplum captae pro recenti interfaciei probatione
└── app/src/main/
    ├── AndroidManifest.xml
    ├── java/com/kiokunominamo/ledger/   Applicatio unius Activity: MainActivity + classes conspectuum / paginarum
    └── res/                             Res M3 manu factae, fontes, icones vectoriales, widget, notitiae
```

## Index mutationum

Editiones recentes; historia plena et notae probationum accuratae in
[CHANGELOG.md](CHANGELOG.md) inveniuntur.

| Versio | Praecipua |
| :--- | :--- |
| main (nondum editus) | **Exemplar chartarum crediticiarum schematis 18**, emendationes primae synchronizationis WebDAV, regressus praedictivus Androidensis, **interfacies Hispanica**, documenta README multilingua, purgatio metadatorum documentorum / licentiae |
| 3.95 | Nucleus designationis in submodulum `kioku-design` extractus; interfacies eadem manet |
| 3.94 | Pagina faciei: 7 praecomposita thematis, Color dynamicus, Lux / Tenebrae / Systema sequi, AMOLED obscurum |
| 3.93 | Nomen Minamo Ledger → Kioku Ledger mutatum; appellationes internae, bases datorum et identitates fasciculorum renovatae |
| 3.92 | Fasciculus Kioku CSV sine iactura + importatio cum praevisione Sprouts / Alipay / WeChat; UID stabiles schematis 17 |
| 3.91 | Intervalla temporis statistica et tendentiae adaptivae; descensus in diagrammata; pagina syngrapharum congruentium |

## Notitia de vita privata

- Kioku Ledger **ex more sine rete** est; nulla praeconia, nullae analyses, nulla
  telemetria, nullum SDK observationis. Sola permissio in manifesto est `INTERNET`,
  quae nonnisi ad WebDAV quam configuras et ad cursus permutationis quos petis adhibetur.
- Codex tuus in memoria privata applicationis manet. Tesserae et praeferentiae
  WebDAV in privatis applicationis `SharedPreferences` servantur; tessera WebDAV
  plano textu in instrumento ipso (non cryptata) servatur, quare instrumentum tuum
  protege et tessera uni applicationi destinata utere.
- Exemplaria et exportationes locales nonnisi iussu tuo fiunt et in spatio
  fasciculorum privato applicationis manent aut in loco quem per selectorem
  fasciculorum systematis elegeris.
- Synchronizatio JSON totius fasciculi est, non ab extremo ad extremum cryptata.
  Termino WebDAV HTTPS utere. In conflictibus nota temporis recentior vincit; si
  utraque pars mutata est, prius exemplar exporta.

## Notae evolutionis

Hoc opus ab auctore designatum est et ope adiutoris AI ad programmandum effectum.

- Architectura, regulae rationis, logica decisionum, emendatio vitiorum et decisiones
  editionis: auctor
- Programma, probationes, documenta et refactio: AI adiuvante, haec omnia ab auctore
  recognita et probata sunt
- Cursus navigationis, synchronizatio WebDAV et interfacies chartarum crediticiarum in instrumento vero (OnePlus 15T / Android 16) exercitati sunt; cetera probationibus automatis teguntur

AI instrumentum est; responsabilitas penes hominem manet. Auctor de rectitudine et securitate datorum respondet.

## Licentia

**Programma proprium et bona notae** Kioku Ledger sub [MIT License](LICENSE) eduntur.

Partes externae licentias suas servant neque sub MIT cadunt:

- **Roboto** et **Material Symbols Rounded** — Apache License 2.0
- **Noto Sans SC / Noto Sans JP** et **Noto Serif JP (pars selecta Kioku Mincho)** — SIL Open Font License 1.1
- **Data lectionis Kanjidic2 (EDRDG)** — CC BY-SA 4.0; **pinyin-data / jieba** — MIT, ad tabulas lectionis nominum sine rete

Textus plenos et notas modificationum vide in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
et [legal/](legal/). `legal/` solos textus licentiarum externarum servat; non est
licentia repositorii. Tabulae lectionis sine rete in
[READING_TABLES.md](docs/READING_TABLES.md) cum licentiis fontium suorum describuntur.

---

*Ultima renovatio: 2026-12-24 (main post v3.95)*
