[English](README.md) | [简体中文](README.zh.md) | **日本語** | [Español](README.es.md) | [Latina](README.la.md)

# Kioku Ledger · 記憶の水面

Kioku Ledger は、ローカルファーストの**厳密な複式簿記**を採用した Android 向け家計簿アプリです。UI は
Kotlin で手作りの View を使って実装しており、**Gradle も AndroidX も Compose も不使用**。アプリ全体は、
小さく透明性の高い `build.sh` / `build.ps1` パイプラインでビルドされます。

- 動作確認済み：OnePlus 15T（PLZ110） / Android 16
- Android 8.0 以上（`minSdk 26`、`targetSdk 36`） · パッケージ `com.kiokunominamo.ledger`
- すべての仕訳は貸借が一致し、帳簿・レポート・インポート・CSV エクスポートはひとつの
  会計モデルを共有します
- 既定でオフライン：ネットワークへアクセスするのは、WebDAV 同期を設定したとき、または為替レートの取得を明示的に実行したときだけです
- 中国語 / 英語 / 日本語 / スペイン語の UI（ラテン語のイースターエッグ付き）、独自の M3 Expressive デザインシステム

![minSdk](https://img.shields.io/badge/minSdk-26-3DDC84)
![targetSdk](https://img.shields.io/badge/targetSdk-36-3DDC84)
![kotlin](https://img.shields.io/badge/kotlin-2.x-7F52FF)
![version](https://img.shields.io/badge/latest%20tag-3.95-6750A4)
![license](https://img.shields.io/badge/license-MIT-2EA44F)

> **現在の `main`** には、未リリースのスキーマ 18 クレジットカードモデル、WebDAV の
> 初回同期修正、予測型の戻る操作への対応、スペイン語 UI の完成、実験的なオフライン AI 明細取り込み、刷新された多言語
> ドキュメントが含まれています。最新のタグ付きリリースは **v3.95**（versionCode 109、
> スキーマ 17）です。詳細は [CHANGELOG.md](CHANGELOG.md) をご覧ください。

## 機能

| 機能 | 内容 |
| :--- | :--- |
| 複式簿記 | 支出・収入・振替・開始残高・返金・手数料の仕訳。厳密な貸借一致の検証と、削除時の追記式逆仕訳（赤伝）に対応 |
| 口座と科目 | フラット / クレジットカード / 売掛金 / 買掛金 / その他の口座グループ、サブカテゴリ 1 階層のカスタム科目ツリー、並べ替えと非表示、口座ごとの通貨 |
| クレジットカード（スキーマ 18、未リリース） | `Credit card` は固定の信用方向を持つ決済手段グループ。貸借対照表上の区分は各口座の残高から導かれ、未払いは負債、払い過ぎは資産になる |
| 分割仕訳 | シンプルなフォームを複数の仕訳行に分割。行ごとに口座・金額・借方／貸方・通貨・レートを指定でき、貸借一致をリアルタイムに確認。分割から戻ると、元の 1 行の下書きに戻る |
| ホームとカレンダー | 今月の支出を大きく表示するヒーロー、収入、収支、科目別予算、日別の収支額を表示する展開可能な月間カレンダー、日付選択、最近の仕訳 |
| 検索と絞り込み | 専用の検索ページ：メモ（割引・返金のメモを含む）に加え、日付・種別・口座・科目・プロジェクト・店舗・タグ・金額の条件を繰り返し追加できる AND 検索。結果はすべての月にまたがり、どの仕訳でも開ける |
| 統計 | 月 / 週 / 年 / 任意期間。科目別・推移・サンキー・コード・ヒートマップ・ラジアルバーの各グラフ。すべてのグラフと凡例から該当する仕訳へドリルダウンできる |
| レポート | 純資産、試算表、会計方程式の検証、口座種別・通貨別の残高、全仕訳の一覧、ごみ箱 |
| 予算と定期記帳 | 科目別の月次予算。毎月 / 毎週 / 隔週 / 毎年 / 平日の定期ルール（中国の祝日に対応）、一時停止、回数、未記帳分の補記 |
| インポートとエクスポート | ロスレスな Kioku CSV パッケージ（`.zip`）、Sprouts 互換 CSV、Alipay CSV、WeChat XLSX。編集可能なプレビュー、口座マッピング、重複排除、インポート前のバックアップに対応 |
| AI 明細取り込み（実験的） | ローカルなコンテキストを選んで外部モデル用のプロンプトをコピーし、共有・クリップボード・`.json` / `.txt` ファイルで JSON を取り込みます。1 行ずつ厳密に検証して下書きを確認：有効な行は微調整して一括取り込み、無効な行は理由を表示し、有効な項目を入力済みの `New record` を開けます。v1 は基軸通貨のみ、エンティティの自動作成なし |
| バックアップと WebDAV | プレビュー / 復元に対応したローカルスナップショット。90 日間のトゥームストーンを備えた、ファイル全体の JSON による WebDAV 同期。再試行可能な MKCOL による親フォルダー作成、互換性のないリモートデータの無条件な上書きなし |
| 外観 | 7 種類のテーマシード、Material You のダイナミックカラー、ライト / ダーク / システム追従モード、AMOLED ダークサーフェス。設定は端末内に保存 |
| ホーム画面ウィジェット | テーマ・カラーモード・アプリの言語に追従する、3×2 の今月の支出＋予算進捗ウィジェット |
| Android のナビゲーション | 予測型の戻る操作（`OnBackInvokedDispatcher`）と共有ポリシー：シート → ダイアログ → 内蔵キーパッド → 分割から単一へ → エディター → 副ペイン / ページ → ホーム → 終了 |
| デザインとアクセシビリティ | M3 Expressive デザインシステムの徹底採用、スプリングモーション、大きなタッチターゲット、主要コントロールのコンテンツ説明、スケーラブルフォント |
| ローカライズ | 简体中文 / English / 日本語 / Español とラテン語のイースターエッグ。システム言語に追従するほか、設定で選択可能 |

## クイックスタート

```bash
git clone --recurse-submodules https://github.com/kioku-no-minamo/kioku-ledger.git
cd kioku-ledger

./build.ps1       # Windows
# or
./build.sh        # Termux / Android device

adb install -r KiokuLedger-3.95.apk
```

デザインコアは [kioku-design](https://github.com/kioku-no-minamo/kioku-design) サブモジュール
（`shared/`、現在 v0.1.1）にあります。新規クローンではこのサブモジュールが必須で、既存のクローンでは
`git submodule update --init --recursive` を実行できます。

ビルド用のツールチェーン、テストコマンド、Termux に関する注意は [docs/BUILDING.md](docs/BUILDING.md) にあります。
サードパーティ製のランタイムライブラリはなく、Gradle のダウンロードも発生しません。

## ドキュメント

ドキュメント全体の索引は [docs/README.md](docs/README.md) です。主要なドキュメントは現在、
簡体字中国語で書かれています。

| ドキュメント | 内容 |
| :--- | :--- |
| [docs/HANDOFF.md](docs/HANDOFF.md) | 現在のエンジニアリング状況、アーキテクチャ、会計上の不変条件、モジュール構成、落とし穴 |
| [docs/BUILDING.md](docs/BUILDING.md) | Windows / Termux でのビルド、ツールチェーン要件、APK 署名、テスト、実機へのデプロイ |
| [docs/DATA_AND_PRIVACY.md](docs/DATA_AND_PRIVACY.md) | スキーマ 18、クレジットカードモデル、複式簿記のルール、インポート / エクスポート、WebDAV、プライバシーと制限事項 |
| [docs/AI_IMPORT.md](docs/AI_IMPORT.md) | 実験的なオフライン AI 明細取り込み：プロンプト作成、厳密な JSON プロトコル、1 行ごとの検証、下書きプレビュー、手動補完、制限 |
| [docs/READING_TABLES.md](docs/READING_TABLES.md) | ディメンション検索で使うオフラインのピンイン / ローマ字読みテーブル（出典・ライセンス付き） |
| [CHANGELOG.md](CHANGELOG.md) | リリース履歴と、未リリースのスキーマ 18 / WebDAV / 戻るキー / スペイン語の作業 |
| [shared/docs/M3E_NOTES.md](shared/docs/M3E_NOTES.md) | 共有 M3 Expressive デザイン仕様 |
| [shared/docs/COPY_STYLE.md](shared/docs/COPY_STYLE.md) | UI 向け文体規範 |

## プロジェクト構成

```text
kioku-ledger/
├── README*.md                 英語版の索引 + 中文 / 日本語 / Español / Latina の翻訳
├── LICENSE                    MIT — Kioku Ledger 自体のコードに適用
├── legal/                     サードパーティのライセンス本文のみ（Apache-2.0、OFL-1.1）
├── THIRD_PARTY_NOTICES.md     コンポーネント単位の帰属表示と改変内容
├── CHANGELOG.md               完全なリリース履歴
├── build.sh / build.ps1       Gradle 不要の APK ビルド
├── deploy.ps1                 ローカルでのビルド / インストール / 起動を補助
├── shared/                    git サブモジュール → kioku-design v0.1.1（純 Kotlin のデザインコア + ドキュメント）
├── docs/                      現行ハンドブック、ビルドガイド、データ / プライバシー文書、読みテーブル
├── tools/                     純 JVM テスト、i18n / M3E / フォントガード、フォントのサブセット化、アイコン取得、開発用 WebDAV サーバー
├── preview/                   Kioku Drop ランチャーアイコンのプレビュー
├── shots/                     最近の UI 検証用リファレンススクリーンショット
└── app/src/main/
    ├── AndroidManifest.xml
    ├── java/com/kiokunominamo/ledger/   単一 Activity アプリ：MainActivity + ビュー / ページクラス
    └── res/                             手作り M3 リソース、フォント、ベクターアイコン、ウィジェット、ライセンス通知
```

## 変更履歴

最近のリリースです。完全な履歴と詳細な検証メモは
[CHANGELOG.md](CHANGELOG.md) にあります。

| バージョン | 主な変更点 |
| :--- | :--- |
| main（未リリース） | **スキーマ 18 のクレジットカードモデル**、WebDAV 初回同期の修正、Android の予測型の戻る操作、**スペイン語 UI**、多言語 README、ドキュメント / ライセンスのメタデータ整理 |
| 3.95 | デザインコアを `kioku-design` サブモジュールへ切り出し。UI の変更なし |
| 3.94 | 外観ページ：7 種類のテーマプリセット、Dynamic Color、ライト / ダーク / システム追従、AMOLED ダーク |
| 3.93 | Minamo Ledger → Kioku Ledger に改名。内部名、データベース、バンドル ID を更新 |
| 3.92 | ロスレスな Kioku CSV パッケージ + Sprouts / Alipay / WeChat のプレビュー付きインポート。スキーマ 17 の安定 UID |
| 3.91 | 統計の時間範囲と適応型トレンド、グラフのドリルダウン、該当する仕訳のページ |

## プライバシーに関する注意

- Kioku Ledger は**既定でオフライン**です。広告、分析、テレメトリー、トラッキング SDK はありません。
  マニフェストの権限は `INTERNET` のみで、設定した WebDAV 同期と、明示的に実行した為替レート取得にだけ使用します。
- 帳簿はアプリ専用のプライベートストレージに保存されます。WebDAV の認証情報と設定は
  アプリのプライベートな `SharedPreferences` に保存され、WebDAV のパスワードは端末上で平文
  （暗号化なし）で保存されます。端末を保護し、アプリ専用のパスワードを使用してください。
- ローカルバックアップとエクスポートは、明示的な操作があったときだけ作成され、アプリ専用の
  ファイル領域またはシステムのファイルピッカーで選択した場所に保存されます。
- 同期はファイル全体の JSON で、エンドツーエンド暗号化はされません。HTTPS の WebDAV エンドポイントを使用してください。
  競合時はより新しいタイムスタンプが優先されます。双方に変更がある場合は、先にバックアップをエクスポートしてください。

## 開発メモ

本プロジェクトは著者が設計し、AI コーディングアシスタントの支援を受けて実装されました。

- アーキテクチャ、会計ルール、意思決定ロジック、デバッグ、リリース判断：著者
- コード、テスト、ドキュメント、リファクタリング：AI が支援し、著者がレビューと検証を実施
- 主要なナビゲーション、WebDAV 同期、クレジットカード UI は実機（OnePlus 15T / Android 16）で検証済み。その他は自動テストでカバー

AI はツールであり、責任は人間に残ります。正確性とデータの安全性については、著者が責任を負います。

## ライセンス

Kioku Ledger の**コードとブランド資産**は、[MIT License](LICENSE) の下で公開されています。

サードパーティのコンポーネントはそれぞれ独自のライセンスに従い、MIT の対象外です：

- **Roboto** と **Material Symbols Rounded** — Apache License 2.0
- **Noto Sans SC / Noto Sans JP** と **Noto Serif JP（Kioku Mincho サブセット）** — SIL Open Font License 1.1
- **Kanjidic2（EDRDG）の読みデータ** — CC BY-SA 4.0、**pinyin-data / jieba** — MIT（オフライン名称検索用の読みテーブル）

全文と改変に関する注記は [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) と [legal/](legal/) を参照してください。`legal/` に置かれているのはサードパーティのライセンス本文のみで、リポジトリ全体のライセンスではありません。オフラインの読みテーブルは、上流のライセンスとあわせて [READING_TABLES.md](docs/READING_TABLES.md) に記載されています。

---

*最終更新：2026-12-24（v3.95 後の main）*
