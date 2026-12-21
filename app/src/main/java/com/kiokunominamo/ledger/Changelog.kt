package com.kiokunominamo.ledger

/** 应用内更新日志：每条带中 / 英 / 日文案，跟随界面语言切换（拉丁语回落英文）。 */
object Changelog {

    class Item(private val zh: String, private val en: String, private val ja: String = en) {
        // 全エントリで日本語を用意（3.5 以降）。拉丁語は英語へフォールバック。
        fun text(): String = when (L.lang) {
            "zh" -> zh
            "ja" -> ja
            else -> en
        }
    }

    class Entry(val version: String, val date: String, val items: List<Item>)

    private fun i(zh: String, en: String, ja: String = en) = Item(zh, en, ja)

    val entries: List<Entry> = listOf(
        Entry("3.95", "2026-12-22", listOf(
            i(
                "重构（无界面改动）：把纯 Kotlin 的设计内核抽到共享仓库 kioku-design，以 git submodule 挂在 shared/。共享 TypeRole、Space / Size / Elev / Shape / StateLayer、ColorMode / ThemePreset / AppearanceRules / AmoledColors、纯颜色数学与 ThemeResolver、M3ESpring 弹簧；Android 侧只留下 AppTheme 的 Dynamic Color 资源读取与账本专属分类色。M3E_NOTES.md / COPY_STYLE.md 移入 shared/docs，作为两个 Kioku App 的单一规范来源。build.ps1 / build.sh 自动编译 shared/src/**/*.kt，测试脚本也加入共享源；仍无 Gradle、无新依赖。抽出前后 Home、Appearance（Dynamic）与 Sakura 预设的 App 内容区域逐像素对比 0 差异；490 项 ledger 测试 + 29 项 design 测试全绿；schema 17 与设备数据不变。",
                "Refactor with no UI changes: the pure-Kotlin design kernel now lives in the shared kioku-design repository, mounted as a git submodule at shared/. Shared: TypeRole; Space / Size / Elev / Shape / StateLayer; ColorMode / ThemePreset / AppearanceRules / AmoledColors; pure colour math and ThemeResolver; M3ESpring. The Android side keeps only AppTheme's Dynamic Color resource lookup and ledger-specific category colours. M3E_NOTES.md and COPY_STYLE.md moved into shared/docs as the single style source for both Kioku apps. build.ps1 / build.sh compile shared/src/**/*.kt automatically and the test scripts include shared sources; still no Gradle and no new dependencies. Before and after extraction, the app content areas of Home, Appearance (Dynamic) and the Sakura preset are pixel-identical (0 differing pixels); 490 ledger tests + 29 design tests pass; schema 17 and device data are unchanged.",
                "リファクタリング（UI 変更なし）：純 Kotlin のデザインカーネルを共有リポジトリ kioku-design へ抽出し、git submodule として shared/ に配置しました。TypeRole、Space / Size / Elev / Shape / StateLayer、ColorMode / ThemePreset / AppearanceRules / AmoledColors、純粋な色計算と ThemeResolver、M3ESpring を共有。Android 側には AppTheme の Dynamic Color リソース読み取りと帳本専用の分類色だけを残しています。M3E_NOTES.md / COPY_STYLE.md は shared/docs に移し、2 つの Kioku App の単一の規範ソースにしました。build.ps1 / build.sh は shared/src/**/*.kt を自動でコンパイルし、テストスクリプトも共有ソースを含みます。Gradle なし・新規依存なしは維持。抽出前後の Home、Appearance（Dynamic）、Sakura プリセットの App コンテンツ領域はピクセル完全一致（差分 0）。ledger 490 件 + design 29 件のテストがすべて通過し、schema 17 と端末データは変わりません。"
            )
        )),
        Entry("3.94", "2026-12-22", listOf(
            i(
                "设置 → 偏好新增「外观」二级页（页面 id 13），四个选项：① Theme：7 套预设 Kioku / Sakura / Matcha / Ocean / Amber / Lavender / Graphite，只换 seed（色相与彩度），角色结构、明度映射与版式不变；② Dynamic Color：Android 12+ 支持时默认开启，使用系统 Material You 色阶；关闭或设备不支持时使用所选预设；点选预设会自动关闭 Dynamic Color，之后可再开启；③ Color Mode：跟随系统（默认）/ 浅色 / 深色，强制模式覆盖系统深浅色，页面、状态栏与桌面小组件同步；④ AMOLED Dark Mode：默认关闭，仅在深色模式下把 surface / 容器压成纯黑到近黑，浅色模式不生效。顶部有当前外观预览；所有外观偏好只存本机 SharedPreferences，不进账本、同步或导出包。无 schema 变更。",
                "Settings → Preferences gains an Appearance secondary page (page id 13) with four options: (1) Theme — seven presets: Kioku, Sakura, Matcha, Ocean, Amber, Lavender and Graphite; only the colour seed changes while roles, tone mapping and layout stay the same. (2) Dynamic Color — on by default when Android 12+ supports it and using the system Material You palette; off or unsupported falls back to the chosen preset; picking a preset turns Dynamic Color off and it can be re-enabled. (3) Color Mode — Follow system (default), Light or Dark; Light/Dark override the system setting and update pages, status bar and widget together. (4) AMOLED Dark Mode — off by default; in dark mode only it turns surface containers pure black to near-black, with no effect in light mode. A current-appearance preview sits on top. All appearance preferences stay in local SharedPreferences and never enter the ledger, sync or export bundles. No schema changes.",
                "設定 → 環境設定に「外観」のサブページ（ページ id 13）を追加し、4 つの項目を用意しました：① Theme：Kioku / Sakura / Matcha / Ocean / Amber / Lavender / Graphite の 7 プリセット。seed（色相と彩度）だけを変え、色の役割・明度マッピング・レイアウトは変えません。② Dynamic Color：Android 12 以上で対応していれば既定でオン、システムの Material You 色階を使用。オフまたは非対応時は選択したプリセットを使用。プリセットを選ぶと Dynamic Color は自動でオフになり、後で再びオンにできます。③ Color Mode：システムに従う（既定）/ ライト / ダーク。強制モードはシステム設定を上書きし、ページ・ステータスバー・ウィジェットが連動します。④ AMOLED Dark Mode：既定はオフ。ダークモード時のみ surface / コンテナを純黒からほぼ黒に落とし、ライトモードでは無効です。上部に現在の外観プレビューを表示。外観設定は端末の SharedPreferences にのみ保存され、帳本・同期・エクスポートには入りません。schema 変更なし。"
            )
        )),
        Entry("3.93", "2026-12-22", listOf(
            i(
                "应用改名 Kioku Ledger（原 Minamo Ledger）。Launcher、About、小组件与四语界面统一改 Kioku；内部标识也一并改名：KiokuBundle / KiokuImport / Kioku CSV 包（format=kioku-ledger-csv）/ kioku_mincho / brand_kioku_mark / Theme.KiokuLedger / KiokuLedgerSelfTest / KiokuLedgerWidget；数据库默认名 kioku-ledger.db（多账本 kioku-ledger-<id>.db）、SharedPreferences 与同步包标识 kioku-ledger、User-Agent、导出文件名与 APK 文件名全部改为 Kioku。保留：包名 com.kiokunominamo.ledger、图标（视觉不变，仅资源名改为 brand_kioku_mark）、作者署名 kioku-no-minamo · 記憶の水面、域名 kiokunominamo.com 与 GitHub 仓库 URL；Changelog 里旧版本的记录保留旧名。按决定不做向前兼容：旧 Minamo CSV 包 / 旧数据库 / 旧 prefs 不自动识别；本机现有账本、books.json 与 prefs 已迁移到 Kioku 命名，919 条凭证完整保留。schema 仍为 17。",
                "Renamed to Kioku Ledger (formerly Minamo Ledger). Launcher, About, widget and all four language tables now say Kioku; internal identifiers follow: KiokuBundle / KiokuImport / Kioku CSV bundle (format=kioku-ledger-csv) / kioku_mincho / brand_kioku_mark / Theme.KiokuLedger / KiokuLedgerSelfTest / KiokuLedgerWidget; the default database is kioku-ledger.db (extra books: kioku-ledger-<id>.db), SharedPreferences and sync bundle id are kioku-ledger, and User-Agent, export file names and APK names all use Kioku. Kept: package com.kiokunominamo.ledger, the icon (visually unchanged; resource renamed brand_kioku_mark), the credit kioku-no-minamo · 記憶の水面, the kiokunominamo.com domain and the GitHub repository URL; older Changelog entries retain the old name. As agreed, no backward compatibility: old Minamo CSV bundles, databases and prefs are not auto-detected; this device's ledger, books.json and prefs were migrated to the Kioku names with all 919 entries retained. Schema remains 17.",
                "アプリ名を Kioku Ledger（旧 Minamo Ledger）に変更しました。ランチャー、About、ウィジェット、四言語の表示を Kioku に統一し、内部識別子も KiokuBundle / KiokuImport / Kioku CSV パッケージ（format=kioku-ledger-csv）/ kioku_mincho / brand_kioku_mark / Theme.KiokuLedger / KiokuLedgerSelfTest / KiokuLedgerWidget に改名。既定のデータベースは kioku-ledger.db（追加の帳本は kioku-ledger-<id>.db）、SharedPreferences と同期パッケージの識別子は kioku-ledger、User-Agent・エクスポート名・APK 名も Kioku に揃えました。パッケージ com.kiokunominamo.ledger、アイコン（見た目は不変、リソース名のみ brand_kioku_mark）、作者署名 kioku-no-minamo · 記憶の水面、ドメイン kiokunominamo.com、GitHub リポジトリ URL は維持し、過去の Changelog は旧名のまま残しています。合意どおり前方互換は取らず、旧 Minamo CSV パッケージ・旧データベース・旧 prefs は自動認識しません。本端末の帳本・books.json・prefs は Kioku 名へ移行済みで、919 件の仕訳はすべて保持されています。schema は 17 のままです。"
            )
        )),
        Entry("3.92", "2026-12-21", listOf(
            i(
                "导入 / 导出体系与 schema 17。设置 → Export CSV 现在可选：① Kioku 无损 CSV 包（.zip，manifest.csv + files.csv + 13 张表：accounts / entries / postings / tags / entry_tags / posting_tags / projects / merchants / budgets / recurring_rules / rates / rate_history / settings；包含隐藏与冲销凭证、归档账户、预算、规则、汇率历史；带 SHA-256、引用与复式平衡校验）；② Sprouts 兼容 19 列 CSV（UTF-16LE、Tab 分隔，保留原币 / 汇率 / 折扣 / 退款 / 转账，不再输出 Kioku 私有列）。旧 hybrid CSV 导入与备份保持可用。新增 Settings → Import CSV 导入页：Kioku 包按稳定 UID 合并或空账本完整恢复（本位币不一致会拦截），预览可排除整笔；Sprouts / 支付宝 GB18030 CSV / 微信 XLSX 统一进入可编辑预览——分页、跨页选择、单笔全字段编辑、批量改账户 / 分类 / 商户 / 项目 / 标签与纳入状态、账户映射（可改类型 / 分组 / 币种 / 显式汇率）、转账开关、撤销与重置；先预览再单事务写入，并在导入前自动生成 JSON 备份。Schema 17：accounts / entries / postings / projects / merchants / tags / budgets / recurring_rules / rate_history 加稳定 UID（旧数据自动回填），新增 import_refs / import_batches，支持同一文件重复导入去重与旧 Sprouts 支出 / 收入 / 转账指纹匹配。默认策略：微信 / 支付宝默认 CNY 且可改币种；微信提现 / 充值默认跳过，显式开启后才作为转账；退款默认配对原交易（可挂旧账本或本批新交易）；支付宝不计收支 / 关闭交易默认跳过；Sprouts 折扣并入原支出、正数 Expense 作为退款、逐笔原币与汇率进入凭证；组合支付 / 缺汇率 / 跨币种不匹配等给出提示或跳过，不猜汇率。限制：Kioku 包按整张凭证合并，预览仅可排除，多腿 / 拆分类凭证请导入后在凭证编辑器修改；不解析加密 XLSX 或旧 XLS；包内不含 WebDAV 凭据 / 语言 / 主题等设备偏好；旧 JSON 备份 / 恢复暂不携带 UID（尚未做迁移）。",
                "Import and export overhaul with schema 17. Settings → Export CSV now offers: (1) a lossless Kioku CSV bundle (.zip: manifest.csv + files.csv + 13 tables — accounts, entries, postings, tags, entry_tags, posting_tags, projects, merchants, budgets, recurring_rules, rates, rate_history, settings — including hidden/reversal vouchers, archived accounts, budgets, rules and rate history, with SHA-256, reference and double-entry balance checks); or (2) a Sprouts-compatible 19-column CSV (UTF-16LE, tab-separated; keeps original currency, rate, discounts, refunds and transfers, and drops Kioku-only columns). The old hybrid CSV import and JSON backups still work. The new Settings → Import CSV page: Kioku bundles merge by stable UID or fully restore an empty book (base-currency mismatch is blocked), and whole vouchers can be excluded in preview; Sprouts, Alipay GB18030 CSV and WeChat XLSX share an editable preview with paging, cross-page selection, full per-row editing, bulk account / category / merchant / project / tag and inclusion changes, account mapping (type, group, currency and explicit rate), the transfer switch, undo and reset. Preview first, then one transaction; a JSON backup is written before importing. Schema 17 adds stable UIDs to accounts, entries, postings, projects, merchants, tags, budgets, recurring_rules and rate_history (old rows are backfilled), plus import_refs / import_batches for same-file deduplication and legacy Sprouts expense / income / transfer fingerprints. Defaults: WeChat / Alipay use CNY unless changed; WeChat withdrawals and top-ups are skipped until the transfer switch is enabled; refunds pair with the original (in this batch or an existing ledger); Alipay neutral and closed rows are skipped; Sprouts discounts fold into the original expense, positive Expense rows become refunds, and each FX row keeps its original amount and rate; combined payments, missing rates and currency mismatches are flagged or skipped rather than guessed. Limits: Kioku bundles merge whole vouchers and can only be excluded in preview — edit multi-leg or split vouchers after import; encrypted XLSX and legacy XLS are not parsed; the bundle excludes device preferences such as WebDAV credentials, language or theme; old JSON backup / restore does not yet carry UIDs.",
                "インポート / エクスポート体系と schema 17。設定 → Export CSV で 2 種類を選べます：① Kioku 無損失 CSV パッケージ（.zip。manifest.csv + files.csv + 13 テーブル：accounts / entries / postings / tags / entry_tags / posting_tags / projects / merchants / budgets / recurring_rules / rates / rate_history / settings。非表示・取消仕訳、アーカイブ口座、予算、ルール、為替履歴を含み、SHA-256・参照・複式バランスを検証）。② Sprouts 互換 19 列 CSV（UTF-16LE・Tab 区切り。原通貨・レート・割引・返金・振替を保持し、Kioku 専用列は出さない）。旧 hybrid CSV インポートとバックアップは引き続き使えます。新しい Settings → Import CSV ページ：Kioku パッケージは安定 UID で統合、空の帳本では完全復元（本位通貨の不一致は拒否）、プレビューで仕訳単位の除外が可能。Sprouts / Alipay GB18030 CSV / WeChat XLSX は共通の編集可能プレビューへ——ページング、ページをまたぐ選択、1 件ごとの全項目編集、口座 / 分類 / 店舗 / プロジェクト / タグと取込状態の一括変更、口座マッピング（種類・グループ・通貨・明示レート）、振替スイッチ、元に戻す / リセット。プレビュー後に 1 トランザクションで書き込み、インポート前に JSON バックアップを自動作成。Schema 17：accounts / entries / postings / projects / merchants / tags / budgets / recurring_rules / rate_history に安定 UID を追加（旧行は自動補完）、import_refs / import_batches を新設し、同一ファイルの重複取込と旧 Sprouts の支出 / 収入 / 振替フィンガープリントを照合。既定：WeChat / Alipay は CNY（変更可能）、WeChat の出金 / 入金は既定でスキップしスイッチを入れた時だけ振替に、返金は原取引へ対応付け（本バッチまたは既存帳本）、Alipay の収支対象外・閉じた取引はスキップ、Sprouts の割引は元支出へ合算・正の Expense は返金・為替は 1 件ごとの原通貨とレートを保持、複合支払い / レート不足 / 通貨不整合は推測せず警告またはスキップ。制限：Kioku パッケージは仕訳単位の統合で、プレビューでは除外のみ。多脚・分割仕訳は取込後に編集。暗号化 XLSX と旧 XLS は非対応。WebDAV 認証情報・言語・テーマなど端末設定は含まない。旧 JSON バックアップ / 復元は UID をまだ保持しません。"
            )
        )),
        Entry("3.91", "2026-12-20", listOf(
            i(
                "Stats 时间范围联动 + 全图点击下钻。口径条新增第四项 Range：月 / 周 / 年 / Range 共用一条范围栏（‹ 范围 › + 搜索筛选入口），" +
                    "点中间可随时选自定义开始 / 结束日期；周 / 年可左右翻周 / 翻年，自定义范围按跨度平移；月仍跟随 Home 月份，切换月份时清掉旧的单日筛选。" +
                    "趋势图改为**跟随所选范围自适应分桶**（≤14 天按日、≤62 天每 7 天、≤400 天按月、更长按年，柱子合计 = hero 总额），修复了月趋势不跟随维度筛选的旧问题。" +
                    "所有视图点击下钻到同一区间 + 当前筛选 + 仅支出的凭证列表：hero → 全部；Donut 切片 / 中心 / 图例 / 分类明细行 → 该分类（含拆分类对应费用腿）；" +
                    "趋势柱 → 该柱日期段；Sankey 节点 / 丝带、Chord 弧 / 丝带 → 付款账户→分类流（Other 聚合项展开为全部底层账户，丝带按 StatsCharts 的精确配对）；" +
                    "Heatmap 格子 / 行标签 / 星期表头、Radial 星期环 / 星期图例 → 科目 / 星期。放大面板里的图形元素同样可点：点图形下钻并收起面板，" +
                    "点空白处仍是放大。新下钻页（id 11，Matching vouchers）按日期分组，banner 写明范围 / 仅支出 / 额外条件 / 当前筛选；点凭证可编辑，" +
                    "关闭 / 保存 / 删除后回下钻页，返回键回 Stats（保留周期、范围、图表 tab 与筛选）。无 schema 变更。",
                "Stats now has linked time ranges and click-to-drill on every view. The period group gains a fourth Range tab: Month / Week / Year / Range " +
                    "share one range bar (‹ range › + search/filter entry); tapping its centre picks a custom start / end date at any time. Week / Year can " +
                    "step by week / year, a custom range shifts by its span, and Month still follows Home's month (changing month clears an old single-day filter). " +
                    "The trend chart is now bucketed to the selected range (≤14 days daily, ≤62 days 7-day chunks, ≤400 days monthly, longer yearly; bars sum to " +
                    "the hero total), fixing the old month trend ignoring dimension filters. Every view drills into the voucher list for the same range, current " +
                    "filters and expenses only: hero → all; Donut slice / centre / legend / category rows → that category (including the matching split legs); " +
                    "trend bar → that bucket's dates; Sankey node / ribbon and Chord arc / ribbon → paying account → category flow (Other aggregates expand to all " +
                    "underlying accounts, ribbons use StatsCharts' exact pairing); Heatmap cell / row label / weekday header and Radial ring / weekday legend → " +
                    "category / weekday. Chart elements inside the enlarged sheet are clickable too: tapping one dismisses the sheet and drills; tapping blank " +
                    "space still enlarges. The new drill page (id 11, Matching vouchers) groups vouchers by date and its banner states range / expenses only / " +
                    "extra condition / active filters; tapping a voucher opens the editor, and closing / saving / deleting returns to the drill page, whose back " +
                    "returns to Stats with period, range, chart tab and filters preserved. No schema changes.",
                "Stats に期間連動と全ビューのクリックでドリルダウンを追加。期間グループに 4 つ目の Range を設け、月 / 週 / 年 / Range が 1 本の範囲バー" +
                    "（‹ 範囲 › + 検索フィルター入口）を共有します。中央タップでいつでも開始 / 終了日を選択でき、週 / 年は前後送り、カスタム範囲は幅だけ移動。" +
                    "月は従来どおり Home の月に追従し、月変更時は古い単日フィルターを解除します。推移グラフは選択範囲に合わせて自動バケット化" +
                    "（14 日以内は日別、62 日以内は 7 日ごと、400 日以内は月別、それ以上は年別。棒の合計 = hero 総額）し、月推移が軸フィルターを" +
                    "無視していた不具合も修正。全ビューから「同じ期間・現在のフィルター・支出のみ」の仕訳一覧へドリルダウンできます：hero → 全件、" +
                    "Donut のスライス / 中央 / 凡例 / 分類行 → その分類（分割仕訳の該当費目も含む）、推移の棒 → その日付範囲、Sankey のノード / リボンと" +
                    "Chord の弧 / リボン → 支払口座 → 分類の流れ（Other 集約は元の全口座に展開、リボンは StatsCharts の厳密な対応付け）、" +
                    "Heatmap のセル / 行ラベル / 曜日ヘッダーと Radial の曜日リング / 曜日凡例 → 科目 / 曜日。拡大シート内の要素も同様にタップでドリルダウンし、" +
                    "シートを閉じて一覧へ移動します（余白タップは従来どおり拡大）。新しいドリルダウンページ（id 11、Matching vouchers）は日付ごとに仕訳を並べ、" +
                    "範囲 / 支出のみ / 追加条件 / 現在のフィルターをバナー表示。仕訳をタップすると編集でき、閉じる / 保存 / 削除後はドリルダウンページへ戻り、" +
                    "戻る操作で Stats へ（期間・範囲・図タブ・フィルターは保持）。schema 変更なし。"
            )
        )),
        Entry("3.90", "2026-12-20", listOf(
            i(
                "About 的「記憶の水面」改用明朝体：新增仅含这 5 个字的 Noto Serif JP Medium 子集（kioku_mincho.ttf，约 4 KB，重命名 Kioku Mincho），" +
                    "只替换署名里「記憶の水面」这一段，拉丁前缀 kioku-no-minamo 仍用 Roboto。根因是中文 / 英文界面原本用 Noto Sans SC 子集，" +
                    "而该子集没有「記 / 憶」→ 这两个字掉到 ROM 系统字体，与「の水面」混出多套字形；专用子集也彻底不再 fallback。" +
                    "字体体检另发现并修复：① API 29+ 的 fallback 链现在为 Roboto → 主 CJK → 另一套 CJK（日语界面补 Noto Sans SC、其它语言补 Noto Sans JP），" +
                    "中文店名 / 日文备注不再掉到系统字体；② Noto Sans SC 子集补了 30 个 GB2312 level-1 之外的现代常用字（来自当前账本真实备注与 Changelog：哔哩哔哩、咖喱、嗨、嗲、栀栀、螺蛳粉、馄饨、馍、鲲、鳕、啰、ー、阈等），当前 941 个账本 CJK 字全部被打包字体覆盖；" +
                    "新增 tools/check_fonts.py 守卫；修复了中 / 英 / 日三种界面里 About 署名像素完全一致。无 schema 变更。",
                "About's 「記憶の水面」 now uses a Mincho typeface: a new Noto Serif JP Medium subset containing only those five glyphs " +
                    "(kioku_mincho.ttf, ~4 KB, renamed Kioku Mincho), applied only to that span of the credit line while the Latin prefix " +
                    "kioku-no-minamo stays Roboto. Root cause: Chinese / English UIs used the Noto Sans SC subset, which lacks 「記 / 憶」, " +
                    "so those two glyphs fell back to the ROM's system font and mixed with 「の水面」 from SC; the dedicated subset removes that fallback entirely. " +
                    "A font audit also fixed: (1) the API 29+ fallback chain is now Roboto → primary CJK → the other bundled CJK family " +
                    "(Noto Sans SC for Japanese UI, Noto Sans JP for the others), so Chinese shop names / Japanese notes no longer drop to the system font; " +
                    "(2) the Noto Sans SC subsets gain 30 modern characters outside GB2312 level-1 (taken from real notes in this book and the Changelog: " +
                    "哔哩哔哩, 咖喱, 嗨, 嗲, 栀栀, 螺蛳粉, 馄饨, 馍, 鲲, 鳕, 啰, ー, 阈, etc.), covering all 941 CJK characters currently in the ledger; " +
                    "(3) a new tools/check_fonts.py guard; the About credit now renders pixel-identically in Chinese / English / Japanese UIs. No schema changes.",
                "About の「記憶の水面」を明朝体に：この 5 文字だけの Noto Serif JP Medium サブセット（kioku_mincho.ttf、約 4 KB、Kioku Mincho に改名）を追加し、" +
                    "署名のうち「記憶の水面」の部分だけに適用。ラテン語の接頭辞 kioku-no-minamo は Roboto のままです。原因は、中国語 / 英語 UI が使っていた " +
                    "Noto Sans SC サブセットに「記 / 憶」がなく、その 2 文字だけ ROM のシステムフォントにフォールバックして「の水面」と混ざっていたこと。" +
                    "専用サブセットによりフォールバックは完全に不要になりました。フォント監査で他にも修正：① API 29+ のフォールバック連鎖を " +
                    "Roboto → 主 CJK → もう一方の同梱 CJK（日本語 UI には Noto Sans SC、それ以外には Noto Sans JP）に。中国語の店名や日本語メモが " +
                    "システムフォントに落ちなくなります。② Noto Sans SC サブセットに GB2312 level-1 外の現代常用字を 30 字追加（実際の帳簿メモと " +
                    "Changelog 由来：哔哩哔哩、咖喱、嗨、嗲、栀栀、螺蛳粉、馄饨、馍、鲲、鳕、啰、ー、阈 など）。現在帳簿にある 941 の CJK 字すべてを同梱フォントで網羅。" +
                    "③ tools/check_fonts.py を追加。中 / 英 / 日 UI の About 署名がピクセル単位で同一になりました。schema 変更なし。"
            )
        )),
        Entry("3.89", "2026-12-20", listOf(
            i(
                "搜索重构为独立整页：入口仍是 Home 月份条右侧的搜索按钮与筛选 chip 主体，旧「Search & filter」底部面板移除。" +
                    "关键字实时搜全部凭证的备注（主备注 / 折扣备注 / 退款备注，含转账与期初），结果带高亮片段；每个搜索条件都显示为可编辑 chip，" +
                    "全部 AND：日期 range（开始 / 结束日期选择器）、类型（支出 / 收入 / 转账 / 期初）、项目、商户、标签、账户（含归档）、" +
                    "科目（选父科目同时命中子分类）、金额 range（本位币，可只填一边）。+ Add condition 添加，点 chip 编辑，× 删除，Clear 一键清空；" +
                    "结果跨全部月份（含转账 / 期初；退款凭证不单列，退款备注挂在原凭证上），最多渲染 80 条并提示；点结果可编辑任意凭证，关闭 / 保存 / 删除后回搜索页。" +
                    "条件复用全局筛选状态，Home / Stats / Reports / Vouchers / 日历共用；Home 的日 / 收支快速筛选进搜索页时转为 Date / Type 条件，" +
                    "日期 range 生效时回 Home 会切到起始月。修复从带系统键盘的搜索框进编辑页时 IME inset 残留把内置金额键盘拉高、编辑页只剩金额的问题。无 schema 变更。",
                "Search is now a standalone full page: the entry points are still the Home month-bar search button and filter chips; the old " +
                    "Search & filter bottom sheet is removed. The keyword field live-searches notes on every entry (main note, discount note, " +
                    "refund notes — including transfers and opening balances) with highlighted snippets. Every condition appears as an editable " +
                    "chip and all conditions are AND: date range (start / end date pickers), type (expense / income / transfer / opening), " +
                    "project, merchant, tag, account (including archived), category (a parent category also matches its subcategories), and " +
                    "amount range (base currency, either side optional). + Add condition adds one, tap a chip to edit, × removes it, Clear removes " +
                    "all. Results span all months (including transfers / opening balances; refund entries stay hidden and their notes appear on " +
                    "the original entry), render up to 80 rows with a hint when truncated, and tapping one opens that voucher for editing — " +
                    "closing, saving or deleting returns to the search page. Conditions reuse the global filter state so Home, Stats, Reports, " +
                    "Vouchers and the calendar follow them; Home's quick day / income-expense filters become Date / Type conditions on entering " +
                    "search, and returning Home jumps to the start month of an active date range. Fixed the stale IME inset that stretched the " +
                    "built-in amount keypad and left only the amount visible when opening an editor from a search field with the keyboard up. " +
                    "No schema changes.",
                "検索を独立した全画面ページに再構成：入口は Home の月バー右の検索ボタンと絞り込みチップのまま、旧 Search & filter ボトムシートは削除。" +
                    "キーワード欄は全仕訳のメモ（主メモ / 割引メモ / 返金メモ。振替・期首残高も含む）を即時検索し、ハイライト付き抜粋を表示。" +
                    "すべての条件は編集可能なチップで表示し、すべて AND：日付範囲（開始 / 終了日ピッカー）、種類（支出 / 収入 / 振替 / 期首残高）、" +
                    "プロジェクト、加盟店、タグ、勘定（アーカイブ含む）、科目（親科目はサブカテゴリにも一致）、金額範囲（基準通貨・片側のみも可）。" +
                    "＋ Add condition で追加、チップをタップして編集、× で削除、Clear で一括解除。結果は全月から検索（振替・期首残高を含み、返金仕訳は単独では" +
                    "表示せず返金メモを元仕訳に表示）し、最大 80 件を描画（省略時はヒント表示）。結果をタップすると任意の仕訳を編集でき、閉じる / 保存 / 削除後は" +
                    "検索ページに戻ります。条件はグローバル絞り込み状態を共有し、Home / Stats / Reports / Vouchers / カレンダーにも適用。Home の日付・収支の" +
                    "クイック絞り込みは検索ページで Date / Type 条件に変換され、日付範囲がある場合は Home に戻ると開始月へ移動します。キーボードを開いた検索欄から" +
                    "編集ページに入ると IME inset が残って金額キーパッドが伸び、金額しか見えなくなる問題も修正。schema 変更なし。"
            )
        )),
        Entry("3.88", "2026-12-20", listOf(
            i(
                "修复 Search & filter 的滚动手势：在已滚动的备注结果 / 筛选列表里向下滑会误拖收起整个面板，而不是把列表滚回顶部。" +
                    "现在 BottomSheet 在手势起点检查触摸位置下是否有还能向上滚的 ScrollView：列表未到顶时下拉交给列表滚动；" +
                    "只有列表到顶后继续下拉才拖动 / 收起面板；横向滑动不误触。向上滑动与点击行为不变，无 schema / i18n 变化。",
                "Fixed Search & filter scrolling: dragging down inside an already-scrolled notes result or filter list used to drag and dismiss " +
                    "the whole sheet instead of scrolling the list back up. BottomSheet now checks for a vertically scrollable child under the " +
                    "gesture start: while the list can still scroll up, the downward swipe stays with the list; only dragging down at the top " +
                    "of the list moves / dismisses the sheet. Horizontal swipes no longer trigger a drag. Upward scroll and taps are unchanged; " +
                    "no schema or i18n changes.",
                "Search & filter のスクロール操作を修正：スクロール済みのメモ結果 / 絞り込みリスト内で下へスワイプすると、" +
                    "リストを上へ戻す代わりにシートごとドラッグされ閉じてしまっていました。BottomSheet がジェスチャ開始点の下にある" +
                    "縦スクロール可能な子 View を確認し、リストがまだ上へスクロールできる間は下スワイプをリストに渡します。" +
                    "リストが先頭に達した後の下スワイプだけがシートをドラッグ / 閉じます。横スワイプではドラッグしません。" +
                    "上方向のスクロールとタップは従来どおり。schema / i18n の変更はありません。"
            )
        )),
        Entry("3.87", "2026-12-20", listOf(
            i(
                "搜索大升级（Search & filter）：搜索框现在可直接搜备注——主备注、折扣备注、以及关联退款凭证的退款备注。" +
                    "覆盖全部凭证、不限月份；输入即显示 Notes 结果（日期 / 科目 / 金额 + 高亮片段），退款 / 折扣备注分别标 Refund / Discount；" +
                    "点一条结果直接打开该凭证。可把当前关键词显式勾成「按备注筛选」（AND 叠加维度 / 日期 / 方向），在 Home、Stats、Reports、Vouchers 全链路生效；" +
                    "Home 显示 Note · “关键词” chip，点它回到搜索面板并回填关键词。支持空白分词 AND、双引号 / 弯引号短语、全角半角与大小写归一；" +
                    "维度搜索升级为与选择器一致的拼音 / 罗马字 / typo 引擎。键盘弹起时面板收成紧凑搜索结果布局（BottomSheet 让出 IME 高度，Clear/Apply 与结果都在键盘上方），" +
                    "收起键盘恢复完整列表。无 schema / 数据迁移。",
                "Search gets a major upgrade (Search & filter): the search field now searches notes directly — the main note, the discount note, " +
                    "and refund notes on linked refund entries. It covers all entries across all months; typing immediately shows a Notes result list " +
                    "(date / category / amount + highlighted snippet), with refund and discount fields labelled Refund and Discount; tap a result to " +
                    "open that entry. The current keyword can be explicitly checked as a note filter (AND with dimensions / day / direction), applying " +
                    "across Home, Stats, Reports and Vouchers; Home shows a Note · “keyword” chip that reopens the search sheet prefilled. " +
                    "Supports whitespace-separated AND terms, quoted phrases, and full-width / case folding. Dimension search now uses the same " +
                    "pinyin / romaji / typo engine as the pickers. While the keyboard is up the sheet switches to a compact results layout " +
                    "(BottomSheet reserves the IME height so results and Clear/Apply stay above it); hiding the keyboard restores the full list. " +
                    "No schema or data migration.",
                "検索を大幅に強化（Search & filter）：検索欄からメモを直接検索できるようになりました。主メモ・割引メモ・関連する返金仕訳の返金メモが対象で、" +
                    "全仕訳・全月が対象です。入力すると Notes 結果（日付 / 科目 / 金額 + ハイライト付き抜粋）を即時表示し、返金・割引は Refund / Discount と表示。" +
                    "結果をタップするとその仕訳を開きます。現在のキーワードは明示的に「メモで絞り込む」としてチェックでき（軸・日付・収支方向と AND）、" +
                    "Home / Stats / Reports / Vouchers 全体に効きます。Home には Note · “キーワード” チップが表示され、タップすると検索欄にキーワードを復元して開きます。" +
                    "空白区切りの AND、二重引用符 / 曲線引用符のフレーズ、全角・大文字小文字の正規化に対応。軸検索はピッカーと同じピンイン / ローマ字 / typo エンジンに強化。" +
                    "キーボード表示中は検索結果用のコンパクト表示に切り替え（BottomSheet が IME 高さを確保し、結果と Clear/Apply がキーボード上に収まります）、" +
                    "キーボードを閉じると通常のリストに戻ります。schema / データ移行はありません。"
            )
        )),
        Entry("3.86", "2026-12-20", listOf(
            i(
                "Home 的 Income / Balance 两张统计卡等高：标题行固定最小高度 18dp（与 Balance 的 chevron 同高）。" +
                    "此前只有右卡被 18dp 箭头撑高 10px，标题与金额基线也随之下移 5–10px，左右看起来一大一小；" +
                    "现在两卡高度一致、标题与金额基线对齐，箭头保留为「结余可进 Reports」的入口。仅布局调整，无数据 / schema 变更。",
                "The Home Income and Balance stat tiles now share the same height: the header row gets a minimum height of 18dp, " +
                    "matching the Balance chevron. Previously only the right tile grew 10px taller because of the 18dp arrow, " +
                    "pushing its label and amount 5–10px lower and making the pair look uneven; now both tiles are equal height " +
                    "with aligned label and amount baselines, while the arrow stays as the affordance into Reports. Layout only — " +
                    "no data or schema changes.",
                "Home の Income / Balance の 2 枚の統計カードを同じ高さに：見出し行の最小高を 18dp（Balance の chevron と同じ高さ）に。" +
                    "これまでは右のカードだけが 18dp の矢印で 10px 高くなり、見出しと金額のベースラインも 5–10px 下がっていました。" +
                    "現在は 2 枚の高さが一致し、見出しと金額のベースラインも揃います。矢印は Reports への入口として残します。" +
                    "レイアウトのみの変更で、データ / schema の変更はありません。"
            )
        )),
        Entry("3.85", "2026-12-20", listOf(
            i(
                "每笔支出新增可选属性「Not in budget」（schema 16）：New record 与 Split entry 的 More 区可勾选，编辑已有凭证会回填；" +
                    "它仍计入本月支出、报表与统计，但 Home 预算条、按科目预算、桌面小组件与预算卡都不计它；退款自动继承该属性。" +
                    "Home 记录行显示 Not in budget 气泡，并直接用实际子分类 / 自定义科目名作标题。同步 / 备份 JSON 带 notInBudget；CSV 暂不携带该属性。",
                "Every expense gains an optional Not in budget attribute (schema 16): toggle it in New record or Split entry under More; " +
                    "editing an existing entry restores the choice. It still counts as spending, in reports and in stats, but is excluded from " +
                    "the Home budget meter, per-subject budgets, the widget and the budget card; refunds inherit the flag. Home rows show a " +
                    "Not in budget pill and use the actual subcategory / custom category name as the title. Sync / backup JSON carries " +
                    "notInBudget; CSV does not carry this attribute yet.",
                "支出の各取引に任意の「Not in budget」属性を追加（schema 16）。New record と Split entry の More で切り替え、編集時は復元。" +
                    "支出・レポート・統計には入りますが、Home の予算メーター・科目別予算・ウィジェット・予算カードからは除外されます。" +
                    "返金は属性を引き継ぎます。Home の行に Not in budget のピルを表示し、実際のサブカテゴリ / カスタム科目名をタイトルにします。" +
                    "同期 / バックアップ JSON は notInBudget を含みますが、CSV はまだ含みません。"
            ),
            i(
                "二级子分类：Accounts & categories 点任意 top-level 支出 / 收入科目 → Add subcategory 新建，列表缩进并显示父级；" +
                    "New record 的科目 chip 先展示 top-level，当前父级有子分类时在下方显示 Subcategory 行（父 chip 保持高亮，点父级可记账到父级）。" +
                    "子分类继承父级图标 / 颜色 / legacyKey；父级预算自动汇总子分类花费，也可单独给子分类设预算；隐藏父级会连同子分类从选择器消失，" +
                    "移动父级时子树跟随，子分类只在兄弟内移动。同步 / 备份保留 parentId。只支持一层；统计按 legacyKey，自定义 / 子分类仍并入 Other。",
                "Two-level subcategories: in Accounts & categories tap any top-level expense / income category → Add subcategory. The list indents " +
                    "children and shows the parent; New record first shows top-level category chips, and when the active parent has children a " +
                    "Subcategory row appears below (the parent chip stays highlighted; tap the parent to post to the parent itself). " +
                    "Subcategories inherit the parent icon / colour / legacyKey. A parent budget rolls up child spending, while children can also " +
                    "have their own budget. Hiding a parent also removes its subtree from pickers; moving a parent moves its subtree; children move " +
                    "only among siblings. Sync / backup keeps parentId. One level only; stats still group by legacyKey, so custom categories and " +
                    "subcategories fold into Other.",
                "2 階層のサブカテゴリ：Accounts & categories で任意のトップレベル支出 / 収入科目をタップ → Add subcategory で追加。一覧は子をインデントし" +
                    "親を表示します。New record はまずトップレベル科目のチップを表示し、選んだ親に子があれば下に Subcategory 行を表示（親チップは選択状態を維持、" +
                    "親をタップすれば親自体に記帳）。子は親のアイコン / 色 / legacyKey を継承。親予算は子の支出を自動合算し、子に個別予算も設定可能。" +
                    "親を隠すと子もピッカーから消え、親の移動に子が追随、子は兄弟内でのみ移動します。同期 / バックアップは parentId を保持。" +
                    "階層は 1 段のみ。統計は legacyKey 集計のため、カスタム / サブカテゴリは Other に合算されます。"
            ),
            i(
                "Recurring 多币种修复：规则金额按账户币种理解与显示（美元账户规则显示 $15.00），到期按记账时最新汇率生成外币凭证——" +
                    "账户腿带原币金额 / 币种 / 汇率快照，科目腿折成本位币。缺汇率时不记、不推进规则，Recurring 行显示 Missing … rate 提示，" +
                    "补齐汇率后下次启动补记；CNY 规则行为不变。",
                "Recurring multi-currency fix: rule amounts are now read and shown in the account's currency (a USD-account rule shows $15.00), " +
                    "and a due occurrence posts at the latest rate: the account leg carries original amount / currency / rate snapshot, while the " +
                    "category leg is converted to base currency. If the rate is missing nothing is posted and the rule does not advance; its row " +
                    "shows a Missing … rate hint, and it catches up on the next launch after the rate is set. CNY rules are unchanged.",
                "Recurring の多通貨を修正：ルール金額は勘定の通貨で解釈・表示し（USD 勘定のルールは $15.00）、期限到来時は最新レートで外貨仕訳を生成。" +
                    "勘定脚は原通貨額 / 通貨 / レートスナップショットを持ち、科目脚は基準通貨に換算されます。レート未設定なら記帳もルール進行もせず、" +
                    "Recurring 行に Missing … rate を表示。レート設定後の次回起動で補記します。CNY ルールは従来どおりです。"
            )
        )),
        Entry("3.84", "2026-12-20", listOf(
            i(
                "账户分组（schema 15）：账户新增 group_key —— Cash / Debit card / Credit card / Online payment / " +
                    "Account receivable / Account payable / Other；在 Accounts & categories 点账户 → Account group 手动选择，新建余额账户保存名字后也会直接弹分组选择；" +
                    "账户列表每行显示当前组。老库无损迁移：只回填明确种子（现金→Cash、微信/支付宝→Online payment、银行卡→Debit card、信用卡→Credit card、" +
                    "Lend→Account receivable、借入款→Account payable），ICBC / CCB / ICBC Visa* / Home 等留 Other 由用户手选。" +
                    "New record 的 Account：超过一个组时显示带勾选的分组 tab，下面显示当前组账户 chip；切组自动选该组第一个账户并保持滚动位置；" +
                    "转账 From 同样分组，To 保持原来平铺 chips（避免把 To 挤到数字键盘后面）；分组只影响展示 / 查找，不改余额、分录、报表。同步 / 备份 JSON 带 groupKey，needsSync 检测组变化。",
                "Account groups (schema 15): accounts gain group_key — Cash / Debit card / Credit card / Online payment / " +
                    "Account receivable / Account payable / Other. Choose it manually via tap account in Accounts & categories → Account group; " +
                    "creating a balance account now opens the group picker right after saving the name; the account list shows the current group under " +
                    "each name. Lossless migration backfills only unambiguous seeds (现金→Cash, WeChat/Alipay→Online payment, Bank card→Debit card, " +
                    "Credit card→Credit card, Lend→Account receivable, 借入款→Account payable); ICBC / CCB / ICBC Visa* / Home stay Other for you to " +
                    "assign. In New record's Account, more than one group shows a checked group-tab row with the active group's account chips below; " +
                    "switching groups auto-selects that group's first account and keeps the scroll position. Transfer From is grouped too while To " +
                    "keeps the original flat chips (so it isn't pushed behind the number pad). Grouping is display/search only — balances, postings " +
                    "and reports are unchanged. Sync/backup JSON carries groupKey and needsSync detects group changes.",
                "口座グループ（schema 15）：口座に group_key を追加 — Cash / Debit card / Credit card / Online payment / Account receivable / " +
                    "Account payable / Other。Accounts & categories で口座をタップ → Account group から手動選択。残高口座を新規作成すると名前保存後に" +
                    "グループ選択が開き、口座一覧の各行にも現在のグループを表示。旧 DB は無損失で移行し、明確なシードだけを埋めます（現金→Cash、" +
                    "WeChat/Alipay→Online payment、Bank card→Debit card、Credit card→Credit card、Lend→Account receivable、借入款→Account payable）。" +
                    "ICBC / CCB / ICBC Visa* / Home は Other のままで手動割り当て。New record の Account はグループが 2 つ以上ならチェック付きの" +
                    "グループ tab を表示し、下に現在グループの口座 chip を表示。グループを切り替えるとその組の先頭口座を自動選択し、スクロール位置を保持。" +
                    "振替の From も同様にグループ化し、To は元のフラット chip のまま（数字キーパッドの後ろに押し出さないため）。グループは表示 / 検索用で、" +
                    "残高・仕訳・レポートは変えません。同期 / バックアップ JSON に groupKey を含め、needsSync はグループ変更も検出します。"
            )
        )),
        Entry("3.83", "2026-12-20", listOf(
            i(
                "New record 两处 UI 收尾：①「Split into multiple legs」原来把「Multi-account · split · FX」放在右侧值里，" +
                    "被左标题挤成只剩 FX 的孤字换行 → 改成 标题 + 副标题 的两行入口（与 Discount 等单行值行区分），说明完整占一行；" +
                    "② Note 字段原来 minLines=2 且 TOP 对齐，Optional note 提示像贴在输入框上沿、下方大片空白 → 改为单行高的 56dp 胶囊" +
                    "（minLines=1 + minHeight=textField + CENTER_VERTICAL），提示与光标垂直居中，输入多行时仍自动长高；" +
                    "Split entry 页的备注字段同步同一改法。",
                "Two New record UI fixes: (1) the split entry previously put 'Multi-account · split · FX' in the right-side value, where the " +
                    "left title squeezed it into an orphan 'FX' line → it is now a two-line entry with title + subtitle, so the description gets " +
                    "the full row width. (2) The Note field used minLines=2 with TOP gravity, so 'Optional note' looked pasted to the top edge " +
                    "with a large empty area below → it is now a 56dp single-line-high pill (minLines=1 + minHeight=textField + CENTER_VERTICAL) " +
                    "with the hint and cursor vertically centred; it still grows automatically for multi-line input. The Split entry page's " +
                    "note field uses the same fix.",
                "New record の UI 2 点を修正：①「Split into multiple legs」の右値に置いていた「Multi-account · split · FX」が左見出しに押され、" +
                    "「FX」だけの孤立改行になっていた → 見出し＋副題の 2 行入口にして説明が 1 行を full に使えるように。② Note 欄が " +
                    "minLines=2・上寄せだったため「Optional note」が上端に貼り付き、下に大きな空白ができていた → 56dp の 1 行分のカプセル" +
                    "（minLines=1＋minHeight=textField＋CENTER_VERTICAL）にし、ヒントとカーソルを縦中央に。複数行入力時は従来どおり自動で伸びる。" +
                    "Split entry ページのメモ欄も同じ修正を適用。"
            )
        )),
        Entry("3.82", "2026-12-20", listOf(
            i(
                "维度选择器统一 + 搜索：Project / Merchant / Tags 共用一个对话框（搜索 → 无 → 新增 → 列表），None / Add 固定前两项；" +
                    "点 Add 会把当前搜索词带进新建输入，已有同名项直接复用；标签改为真正原地多选（勾选只更新该行、已选计数与标签行，" +
                    "不重建编辑页 / 不重开弹窗，滚动位置不跳；None 清空、过滤时保留已选、重开保持选中）。搜索支持中文拼音全拼+首字母、" +
                    "日文假名与汉字 per-character 罗马字、拉丁原文；多字用 DP 对齐每字读音（学校←gakkou、食べ放題←tabehoudai、東京←toukyou），" +
                    "typo / 无匹配仍按编辑距离排序并标 No exact match，同分按常用度；不自动改写输入。汉字读音表由 tools/build_reading_tables.py " +
                    "从 Kanjidic2 / pinyin-data 生成（两个 assets TSV，约 202KB raw / 100KB 压缩）。",
                "Unified dimension picker + search: Project / Merchant / Tags now share one dialog (Search → None → Add → list), with None and " +
                    "Add pinned to the top; Add carries the current query into the new-name input and reuses an existing identical name. Tags are " +
                    "truly in-place multi-select: a tick only updates that row, the selected count and the editor tag row — no editor rebuild, no " +
                    "dialog reopen, no scroll jump; None clears all, filtering keeps hidden selections, reopening keeps the ticks. Search covers " +
                    "Chinese pinyin (full + initials), Japanese kana and per-character kanji romaji, and literal Latin text; a DP aligns one reading " +
                    "per character (学校←gakkou, 食べ放題←tabehoudai, 東京←toukyou). Typos and no-match queries are still ranked by edit distance " +
                    "and labelled 'No exact match', with commonness as tie-break; input is never silently rewritten. Per-character reading tables " +
                    "are generated by tools/build_reading_tables.py from Kanjidic2 / pinyin-data (two asset TSVs, ~202KB raw / ~100KB compressed).",
                "軸ピッカーを統一＋検索：Project / Merchant / Tags が同じダイアログを共有（検索 → なし → 追加 → 一覧）、「なし」「追加」は先頭 2 行に固定。" +
                    "「追加」は現在の検索語を新規名入力へ引き継ぎ、同名があれば既存を再利用。タグは真のインプレース複数選択に変更（チェックはその行・" +
                    "選択件数・編集画面のタグ行だけを更新し、編集画面の再構築もダイアログの再表示もせずスクロール位置を保つ。なしで全解除、絞り込み中も" +
                    "隠れた選択を保持、再表示でもチェック維持）。検索は中国語拼音（全拼＋頭文字）、日本語かな・漢字の 1 字ごとのローマ字、ラテン原文に" +
                    "対応。文字ごとの読みを DP で連結（学校←gakkou、食べ放題←tabehoudai、東京←toukyou）。誤記・完全一致なしでも編集距離順に並べ" +
                    "「No exact match」を表示し、同点は常用度順。入力を勝手に書き換えない。漢字の読み表は tools/build_reading_tables.py が Kanjidic2 / " +
                    "pinyin-data から生成（assets の TSV 2 本、約 202KB raw / 約 100KB 圧縮）。"
            )
        )),
        Entry("3.81", "2026-12-19", listOf(
            i(
                "1.5 字体收尾：411dp 手机 + font_scale 1.5 下 Reports hero 的「Assets − liabilities」仍被右侧 All checks pass 挤成两行 → " +
                    "stackBottom 在 fontScale > 1.35 时也改为上下两行。1.5 审计补充：Stats 正常；New record 分类 2 列 + keypad 完全；" +
                    "Settings 行文字换行但完整（Language / 语言 在 1.5 会折两行，可读）；Reports compare 两格标签在 1.5 允许折行。",
                "Font 1.5 wrap-up: on a 411dp phone with font_scale 1.5 the Reports hero 'Assets − liabilities' was still squeezed into two lines " +
                    "by All checks pass on the right → stackBottom now also stacks when fontScale > 1.35. 1.5 audit additions: Stats is fine; " +
                    "New record 2-column categories + keypad complete; Settings row text wraps but remains complete (Language / 语言 wraps to two " +
                    "lines at 1.5, readable); Reports compare labels may wrap at 1.5",
                "1.5 フォントの仕上げ：411dp スマホ + font_scale 1.5 で Reports hero の「Assets − liabilities」が右の All checks pass に押され" +
                    "まだ 2 行になるため、stackBottom を fontScale > 1.35 でも上下 2 行に。1.5 監査の追加：Stats 正常、New record は分類 2 列＋" +
                    "キーパッド完全、Settings の行テキストは折り返すが完全（Language / 语言 は 1.5 で 2 行になるが読める）、Reports の compare " +
                    "ラベルは 1.5 で折り返しを許容"
            )
        )),
        Entry("3.80", "2026-12-19", listOf(
            i(
                "多屏幕规格 / 多字体倍率审计与修复：新增 360dp 小屏（density 540）、800dp 平板、914dp expanded、1280dp wide、" +
                    "888×409dp 横屏矮窗等验证。新发现并修复：① 360dp 窄屏即便 fontScale=1.0 也放不下 Reports「标题 + 状态 + 48dp 箭头」" +
                    "一行——stackStatus 条件加上 screenWidthDp < 390，Accounting equation 不再折两行；② 360dp + 1.15/1.3 时 Reports hero" +
                    "「Assets − liabilities」被右侧状态挤成两行——窄屏 + 大字体时把公式与 All checks pass 改上下两行。方向键 / FAB 与滚动行关系保持 Material 默认。",
                "Multi-screen / multi-font-scale audit and fixes: added 360dp small phone (density 540), 800dp tablet, 914dp expanded, 1280dp wide, " +
                    "888×409dp landscape short-window checks. Found and fixed: (1) at 360dp even fontScale=1.0 cannot fit the Reports title + " +
                    "status + 48dp chevron in one row — stackStatus now also triggers for screenWidthDp < 390, so Accounting equation no longer " +
                    "wraps; (2) at 360dp with 1.15/1.3 the Reports hero 'Assets − liabilities' was squeezed by the status to two lines — " +
                    "on narrow width + large font the formula and All checks pass stack vertically. FAB-over-scrolling-row behaviour remains " +
                    "Material default",
                "複数画面サイズ／複数フォント倍率の監査と修正：360dp 小型（density 540）、800dp タブレット、914dp expanded、1280dp wide、" +
                    "888×409dp 横画面ショートウィンドウを確認。発見・修正：① 360dp では fontScale=1.0 でも Reports の「タイトル＋状態＋48dp 矢印」が" +
                    "1 行に収まらない—stackStatus 条件に screenWidthDp < 390 を追加し、Accounting equation の 2 行折り返しを解消。" +
                    "② 360dp + 1.15/1.3 では Reports hero の「Assets − liabilities」が右の状態に押されて 2 行になるため、" +
                    "狭幅＋大フォントでは数式と All checks pass を上下 2 行に。FAB とスクロール行の重なりは Material 標準のまま"
            )
        )),
        Entry("3.79", "2026-12-19", listOf(
            i(
                "FAB 安全区与 1.3 弹层审计：① pageBottomInset 124 → 136dp（FAB 顶边 = 70 + 56 = 126dp，+10dp 余量），" +
                    "列表滚到底时最后一行不会被 FAB 压住；② fontScale > 1.2 时 Home 日期子标题行右侧留出 FAB 安全区" +
                    "（Size.fab + Space.l），1.3 下日期行金额不再被 FAB 遮住；③ 1.3 审计补全：FilterSheet 布局完整（搜索 hint 单行截尾）、" +
                    "DatePicker 月历/取消/确定完整、TimePicker 滚轮/取消/确定完整；④ 1.5 字体 Home 审计：hero / tiles / 日历 / 计数 / 日期行仍完整。" +
                    "仍保留 Material 默认行为：FAB 浮在滚动行之上（下滚收起），未给每一行预留右侧 FAB 宽度。",
                "FAB safety and 1.3 overlay audit: (1) pageBottomInset 124→136dp (FAB top = 70 + 56 = 126dp, +10dp margin) so the last " +
                    "list item clears the FAB at max scroll; (2) at fontScale > 1.2 the Home date subheader gets a FAB-safe right inset " +
                    "(Size.fab + Space.l), so the day amount is no longer covered by the FAB at 1.3; (3) completed the 1.3 audit — FilterSheet " +
                    "layout is complete (search hint clips at the end), DatePicker month grid/Cancel/OK complete, TimePicker wheels/Cancel/OK " +
                    "complete; (4) 1.5 font audit: Home hero / tiles / calendar / count / date row remain intact. Retained Material behaviour: the " +
                    "FAB floats over scrolling rows (hides while scrolling down); per-row right-side FAB reservation is not added",
                "FAB 安全領域と 1.3 オーバーレイ監査：① pageBottomInset 124→136dp（FAB 上端 = 70 + 56 = 126dp、+10dp 余裕）で、" +
                    "最下部までスクロールしたとき最後の行が FAB に隠れない。② fontScale > 1.2 のとき Home の日付サブヘッダー右側に " +
                    "FAB 安全領域（Size.fab + Space.l）を确保し、1.3 で日付行の金額が FAB に隠れない。③ 1.3 監査を補完：FilterSheet は" +
                    "レイアウト完全（検索ヒントは 1 行で末尾が切れる）、DatePicker は月グリッド／Cancel／OK 完全、TimePicker はホイール／" +
                    "Cancel／OK 完全。④ 1.5 フォントの Home 監査：hero／タイル／カレンダー／件数／日付行は維持。" +
                    "Material 標準の挙動は維持：FAB はスクロール行の上に浮く（下スクロールで収納）、行ごとの右側 FAB 幅予約はしない"
            )
        )),
        Entry("3.78", "2026-12-19", listOf(
            i(
                "Reports 体检卡头部在标准 / 大字体下自适应：fontScale > 1.05 时把状态（Balanced / Equation holds）从标题同一行移到" +
                    "标题下方第二行，标题保持单行、48dp chevron 留在右上；状态仍是独立 focusable TalkBack 节点。0.9 / 1.0 保持原来的" +
                    "「标题 + 状态 + 箭头」单行紧凑布局。1.15 / 1.3 下「Accounting equation」不再被挤成两行。",
                "Reports check-card headers adapt at standard/large fonts: when fontScale > 1.05 the status (Balanced / Equation holds) moves " +
                    "from the title row to a second line under the title, so the title stays on one line and the 48dp chevron stays top-right; " +
                    "the status is still an independent focusable TalkBack node. At 0.9 / 1.0 the original compact title + status + arrow " +
                    "single-row layout stays. 'Accounting equation' no longer wraps to two lines at 1.15 / 1.3",
                "Reports チェックカードのヘッダーを標準／大フォントで可変に：fontScale > 1.05 のとき状態（Balanced／Equation holds）を" +
                    "タイトル行からタイトル直下の 2 行目へ移し、タイトルは 1 行のまま、48dp chevron は右上に残します。状態は独立した " +
                    "focusable TalkBack ノードのまま。0.9／1.0 は従来の「タイトル＋状態＋矢印」1 行のコンパクト配置を維持。" +
                    "1.15／1.3 で「Accounting equation」が 2 行に折り返さなくなりました"
            ),
            i(
                "继续 1.3 大字体审计：New record 分类 2 列全名 + keypad 完整；MoreSheet 四行全部可见；Set monthly budget 对话框 8 个分类 + " +
                    "Copy last month's budgets + Cancel 全部可见；Stats / Settings / Reports 正常。FAB 浮动在中段滚动内容之上仍是 Material 默认行为（滚动下移时 FAB 收起）；" +
                    "FilterSheet / DatePicker / TimePicker 等其余弹层在 1.3 尚未逐项走查。",
                "Extended the 1.3 large-font audit: New record category names in 2 columns + complete keypad; all four MoreSheet rows visible; " +
                    "the Set monthly budget dialog shows all 8 categories + Copy last month's budgets + Cancel; Stats / Settings / Reports fine. " +
                    "The FAB still floats over mid-scroll content (standard Material behaviour; it hides when scrolling down); the remaining overlays " +
                    "(FilterSheet / DatePicker / TimePicker etc.) have not yet been individually audited at 1.3",
                "1.3 大フォント監査を継続：New record は分類 2 列・全名称＋キーパッド完全、MoreSheet は 4 行すべて表示、" +
                    "Set monthly budget ダイアログは 8 カテゴリ＋Copy last month's budgets＋Cancel すべて表示。Stats／Settings／Reports 正常。" +
                    "FAB がスクロール中段の内容上に浮くのは Material の標準挙動（下スクロールで収納）。FilterSheet／DatePicker／TimePicker 等の" +
                    "その他のオーバーレイは 1.3 で個別監査未実施"
            )
        )),
        Entry("3.77", "2026-12-19", listOf(
            i(
                "小屏 / 标准字体适配（把 Standard、Large 当基线，而不是只按 Small 调版）：" +
                    "① 日历收起态去掉多余的方形底色——3.75 把 panel 左右内衬归零后，这层方底盖住了 16dp 圆角；" +
                    "现在只有动画 overlay plate 是不透明色板，日历面板在 0.9 / 1.0 / 1.15 / 1.3 字体下都保持圆角完整；" +
                    "② Home「Recent entries」计数口径从标题右侧移到标题下一行左侧（41 · this month），右下角 FAB 在标准 / 大字体 / 窄屏下不再压住计数；" +
                    "③ New record 分类 chip：fontScale > 1.05 时改 2 列（小字体仍 3 列），Transport / Shopping / Education 不再截成 Trans… / Shopp… / Educat…",
                "Small-screen / standard-font adaptation (treat Standard and Large as the baseline rather than tuning only for Small): " +
                    "(1) the collapsed calendar had an extra square background — after 3.75 removed the panel's horizontal padding, that square " +
                    "covered the 16dp rounded corners; now only the animation overlay plate is opaque, and the panel keeps its rounded corners at " +
                    "0.9 / 1.0 / 1.15 / 1.3 font scales; (2) the Home 'Recent entries' count scope moved from the title's trailing slot to a " +
                    "left-aligned subline under the title (41 · this month), so the bottom-right FAB no longer covers it at standard / large " +
                    "fonts or narrow widths; (3) editor category chips switch from 3 to 2 columns when fontScale > 1.05 (still 3 at small), so " +
                    "Transport / Shopping / Education are no longer ellipsized to Trans… / Shopp… / Educat…",
                "小画面／標準フォント対応（Small だけでなく Standard・Large を基準に）：① 折りたたみカレンダーの余分な四角い背景を削除—" +
                    "3.75 で panel の左右パディングを 0 にした後、この四角が 16dp の角丸を覆っていました。アニメーション用の overlay plate だけを" +
                    "不透明にし、0.9 / 1.0 / 1.15 / 1.3 のフォント倍率で角丸が保たれます。② Home「Recent entries」の件数口径をタイトル右から" +
                    "タイトル下一行の左寄せ（41 · this month）へ移動し、右下の FAB が標準／大フォントや狭い幅でも件数を隠さないように。" +
                    "③ New record の分類チップは fontScale > 1.05 で 2 列に（小フォントは 3 列のまま）。Transport／Shopping／Education が" +
                    "Trans…／Shopp…／Educat… と省略されなくなりました"
            ),
            i(
                "验证：font_scale 1.15 —— Home 日历圆角完整、计数换行显示在 FAB 左侧安全区、hero / tiles 自动缩字仍单行；" +
                    "New record 分类 2 列全名显示、keypad 完整；Stats / Settings 正常；Reports 标题「Accounting equation」在 1.15 换两行（不截断）。" +
                    "font_scale 1.3 —— Home hero / tiles / 日历仍完整。已恢复设备 font_scale 0.9（用户 Small）并确认 Home / 日历圆角正常；未改 DB",
                "Verified at font_scale 1.15: Home calendar rounded corners intact, count sits in the FAB-safe area on its own line, hero/tiles " +
                    "auto-shrink and stay single-line; New record shows all 2-column category names with a complete keypad; Stats and Settings are " +
                    "fine; the Reports 'Accounting equation' title wraps to two lines at 1.15 without clipping. At font_scale 1.3, Home hero / tiles / " +
                    "calendar remain intact. Restored the device's user setting font_scale 0.9 (Small) and confirmed Home / rounded calendar; DB untouched",
                "font_scale 1.15 で検証：Home カレンダーの角丸が完全、件数は FAB の安全領域に別行で表示、hero／タイルは自動縮字で 1 行のまま。" +
                    "New record は分類 2 列で全名称表示、キーパッドも完全。Stats／Settings は正常。Reports の「Accounting equation」は 1.15 で 2 行に" +
                    "折り返すが切れない。font_scale 1.3 でも Home の hero／タイル／カレンダーは崩れない。端末の font_scale 0.9（ユーザーの Small）へ" +
                    "戻し、Home／カレンダー角丸を確認。DB は未変更"
            )
        )),
        Entry("3.76", "2026-12-19", listOf(
            i(
                "FAB「记一笔」只保留在 Home：之前 showPage 是「除编辑页外全部显示」，所以 Settings、Stats、Reports、" +
                    "Accounts、Recurring、Vouchers、Rates、Backups 都挂着一个全局 FAB。现在改为只有 Home（p==0）显示；" +
                    "Home 的滚动收起 / 放回、container transform 返回落回 FAB、homeScrollY 恢复都不变。其他页面回 Home 即可记一笔；" +
                    "Accounts / Recurring 本身有 Add 入口，不再出现重复或遮挡列表的悬浮按钮。",
                "The 'New record' FAB now lives on Home only: showPage previously showed it on every page except the editor, so Settings, " +
                    "Stats, Reports, Accounts, Recurring, Vouchers, Rates and Backups all carried a global FAB. Now only Home (p == 0) shows it; " +
                    "Home scroll hide/show, container-transform return-to-FAB and homeScrollY restore are unchanged. Other pages return to Home " +
                    "to add a record; Accounts / Recurring already have their own Add affordances, so no duplicate or list-covering FAB",
                "「記録する」FAB は Home のみに表示：これまで showPage は編集ページ以外すべてで表示していたため、Settings、Stats、Reports、" +
                    "Accounts、Recurring、Vouchers、Rates、Backups にもグローバル FAB がありました。p==0 のときだけ表示するよう変更。" +
                    "Home のスクロール収納／再表示、container transform の FAB への戻り、homeScrollY 復元は維持。他ページからは Home に戻って記録。" +
                    "Accounts／Recurring には独自の Add があり、重複やリストを覆う FAB はなくなります"
            )
        )),
        Entry("3.75", "2026-12-19", listOf(
            i(
                "P0 无障碍与对比度：① 给 Home hero / Income tile / 日历选日（以及 m3InputChip、m3ConnectedButtonGroup 的期间、图表模式等）" +
                    "加 isSelected + 本地化 stateDescription（a11y_selected / a11y_not_selected，API30+）；" +
                    "② Reports 体检卡小字：网格标签 LabelSmall 11→BodySmall 12sp、compare/stat/diff 标签改满色、autoAmount 最小 11→12sp；" +
                    "实测深色对比度：Trial 标签 7.18:1、Accounting compare 5.99:1、展开网格 5.83:1（均 ≥4.5）；" +
                    "③ 整卡可点时分离节点：Home hero 的 56dp 预算按钮是独立 clickable 节点（contentDescription「Set monthly budget」，实测 56.4dp）；" +
                    "Reports 体检卡的 status 改为独立 focusable 节点（本地化描述），chevron 做成 48dp 独立可点按钮（Expand/Collapse explanation）；" +
                    "三枚「通过」胶囊去掉底色、只留图标+文字；会计等式 6 个网格 cell 收进展开区",
                "P0 accessibility & contrast: (1) Home hero / Income tile / selected calendar day (plus m3InputChip and m3ConnectedButtonGroup " +
                    "period and chart-mode controls) now set isSelected + localized stateDescription (a11y_selected / a11y_not_selected, API 30+); " +
                    "(2) Reports check-card small text: grid labels LabelSmall 11→BodySmall 12sp, compare/stat/diff labels full colour, " +
                    "autoAmount minimum 11→12sp; measured dark-theme contrast: Trial labels 7.18:1, Accounting compare 5.99:1, expanded grid " +
                    "5.83:1 (all ≥4.5); (3) separate nodes for whole-card actions: Home hero's 56dp budget button is its own clickable node " +
                    "(contentDescription 'Set monthly budget', measured 56.4dp); Reports status is an independent focusable node with localized " +
                    "description and the chevron is a 48dp independent button (Expand / Collapse explanation); the three pass pills lose their " +
                    "pill backgrounds; the six accounting-equation grid cells move into the expanded area",
                "P0 アクセシビリティとコントラスト：① Home hero／Income タイル／カレンダー選択日（および m3InputChip、m3ConnectedButtonGroup の" +
                    "期間・グラフモード等）に isSelected + ローカライズ stateDescription（a11y_selected / a11y_not_selected、API30+）を追加。" +
                    "② Reports チェックカードの小文字：グリッドラベル LabelSmall 11→BodySmall 12sp、compare/stat/diff ラベルをフルカラー、" +
                    "autoAmount 最小 11→12sp。ダークテーマ実測コントラスト：Trial ラベル 7.18:1、Accounting compare 5.99:1、展開グリッド 5.83:1" +
                    "（すべて ≥4.5）。③ カード全体タップ時にノードを分離：Home hero の 56dp 予算ボタンは独立 clickable ノード" +
                    "（contentDescription「Set monthly budget」、実測 56.4dp）。Reports の status は独立 focusable ノード（ローカライズ説明）、" +
                    "chevron は 48dp の独立ボタン（Expand／Collapse explanation）。3 つの「合格」ピルは底色を外してアイコン+文字のみに、" +
                    "会計等式の 6 グリッドセルは展開領域へ移動"
            ),
            i(
                "P1：深色 primaryContainer — Ramp.at 改为线性光混色（相对亮度线性，tone30 不再 sRGB 中段偏亮偏艳）；" +
                    "日历日期格加高到 48dp（calendarRow=48，panel 左右内衬 0），实测触摸目标约 50×48dp（149×143px）；" +
                    "环形图图例列出全部分类（含第 5 段）并给 contentDescription 完整摘要；" +
                    "三处计数标口径：Home「41 · this month」、Stats 指标改「Expense records」、Settings 导出「804 · visible vouchers」；" +
                    "Settings Rate 读屏「Rate: 7 of 8 currencies registered」，Sync now 在 WebDAV 未配置时禁用（enabled=false，读屏含最后同步与禁用原因）；" +
                    "About 两个按钮统一 TONAL；Import CSV 预览弹窗写明按 Entry ID 合并、原地更新、不会整体覆盖或删除",
                "P1: dark primaryContainer — Ramp.at now mixes in linear light (relative luminance is linear; tone 30 no longer sRGB-bright/saturated); " +
                    "calendar day cells raised to 48dp (calendarRow=48, panel horizontal padding 0), measured touch target ~50×48dp (149×143px); " +
                    "donut legend lists every category (including the 5th segment) and the chart contentDescription carries a full summary; " +
                    "count scopes labelled: Home '41 · this month', Stats 'Expense records', Settings export '804 · visible vouchers'; " +
                    "Settings Rate reads 'Rate: 7 of 8 currencies registered'; Sync now is disabled when WebDAV is unconfigured " +
                    "(enabled=false, spoken copy includes last sync and disabled reason); About's two buttons share TONAL style; CSV import preview " +
                    "explains merge-by-Entry-ID, in-place updates and no wholesale overwrite/deletion",
                "P1：ダーク primaryContainer — Ramp.at を線形光混合に変更（相対輝度は線形、tone30 が sRGB 中間の明るさ・彩度過剰にならない）。" +
                    "カレンダー日付セルを 48dp に（calendarRow=48、panel 左右内挿 0）、タッチターゲット実測約 50×48dp（149×143px）。" +
                    "ドーナツ図の凡例を全カテゴリ（5 番目のセグメント含む）にし、contentDescription に完全な要約を追加。" +
                    "3 つの件数の範囲を明示：Home「41 · this month」、Stats「Expense records」、Settings 書き出し「804 · visible vouchers」。" +
                    "Settings の Rate 読み上げ「Rate: 7 of 8 currencies registered」、WebDAV 未設定時は Sync now を無効化（enabled=false、" +
                    "読み上げに前回同期と無効理由を含む）。About の 2 ボタンを TONAL に統一、CSV 取り込みプレビューに Entry ID で統合・" +
                    "その場で更新・全体上書きや削除なしを明記"
            ),
            i(
                "新增 10 个四语 key：a11y_selected / a11y_not_selected / expand_details / collapse_details / a11y_rate_count / " +
                    "a11y_sync_last / a11y_sync_disabled / scope_home_month / scope_live_vouchers / stats_donut_a11y；" +
                    "import_preview_body 与 stats_count 改写（i18n 440 / used=387，另有 5 个动态分支引用的 a11y key）。" +
                    "验证：Home 点 hero → selected 节点切到 hero；点 Income → selected 切到 Income tile；点 12/16 → selected 节点含日期格（约 50×48dp）；" +
                    "Reports 展开/收起、状态节点、chevron 48dp 节点、网格显隐；Settings Rate/Sync/About/Export；无 FATAL",
                "Added 10 four-language keys: a11y_selected / a11y_not_selected / expand_details / collapse_details / a11y_rate_count / " +
                    "a11y_sync_last / a11y_sync_disabled / scope_home_month / scope_live_vouchers / stats_donut_a11y; rewrote " +
                    "import_preview_body and stats_count (i18n 440 / used=387, plus 5 a11y keys referenced through dynamic branches). Verified: " +
                    "tapping Home hero moves the selected node to the hero; tapping Income moves it to the Income tile; tapping Dec 16 adds the day " +
                    "cell (≈50×48dp) to selected; Reports expand/collapse, status nodes, 48dp chevron nodes and grid visibility; Settings " +
                    "Rate/Sync/About/Export; no FATAL",
                "4 言語の key を 10 個追加：a11y_selected / a11y_not_selected / expand_details / collapse_details / a11y_rate_count / " +
                    "a11y_sync_last / a11y_sync_disabled / scope_home_month / scope_live_vouchers / stats_donut_a11y。import_preview_body と " +
                    "stats_count を改稿（i18n 440 / used=387、ほかに動的分岐で参照する a11y key 5 個）。検証：Home の hero をタップすると " +
                    "selected ノードが hero に、Income をタップすると Income タイルに、12/16 をタップすると日付セル（約 50×48dp）が selected に追加。" +
                    "Reports の展開／収納、status ノード、48dp chevron ノード、グリッドの表示切替。Settings の Rate／Sync／About／Export。FATAL なし"
            )
        )),
        Entry("3.74", "2026-12-19", listOf(
            i(
                "Expressive 卡片交互（只给真正有动作的卡片按压反馈，不给纯展示卡装假按钮）：" +
                    "① Stats「More views」四张图卡整卡可点：ripple + pressScale 0.985，新增 expand 图标与「点按放大图表」提示；" +
                    "点击打开 BottomSheet 放大图（同一份数据、同一套 chart 样式，Sankey/Chord 360dp、Heat 340dp、Radial 360dp，带标题/说明/关闭）；" +
                    "空数据卡不可点；② Reports 试算平衡 / 会计等式卡：ripple + pressScale + down→up 箭头，点按展开/收起解释" +
                    "（新 hint 文案，alpha effects + 位移/旋转 spatial 都由 SpringValue 驱动）；③ 账户分组卡 → Accounts & categories 页" +
                    "并直接滚到 Assets 区（新增 accountsOpenAtAccountsSection / focusAccounts）；④ By currency 卡 → Rates 页" +
                    "（卡内「Rate ›」入口 + ripple + pressScale）；⑤ hero / 筛选 banner / 其他纯展示卡保持无按压",
                "Expressive card interactions — press feedback only where a real action exists, never fake buttons on read-only cards: " +
                    "(1) all four Stats 'More views' chart cards are tappable end-to-end with ripple + pressScale 0.985 and an expand icon / " +
                    "'Tap to enlarge chart' hint; tapping opens a BottomSheet with a larger chart of the same data and styling (Sankey/Chord " +
                    "360dp, Heat 340dp, Radial 360dp, title/description/close); empty-data cards stay non-clickable; (2) Reports trial-balance and " +
                    "accounting-equation cards get ripple + pressScale + down→up chevron and toggle an explanation (new hint copy; alpha " +
                    "effects + shift/rotation spatial, all SpringValue-driven); (3) account group cards open Accounts & categories scrolled to " +
                    "the Assets section (new accountsOpenAtAccountsSection / focusAccounts); (4) the By-currency card opens Rates via a " +
                    "'Rate ›' affordance, ripple + pressScale; (5) hero / filter banner / other display cards remain static",
                "Expressive カード操作 — 本当に動作があるカードだけに押下フィードバック（表示専用カードに偽ボタンは付けない）：" +
                    "① Stats「More views」の 4 枚のグラフカードをカード全体でタップ可能に（ripple + pressScale 0.985、expand アイコンと" +
                    "「タップでグラフを拡大」ヒントを追加）。タップすると同じデータ・同じ chart スタイルの拡大図を BottomSheet で表示" +
                    "（Sankey/Chord 360dp、Heat 340dp、Radial 360dp、タイトル／説明／閉じる）。空データのカードはタップ不可。" +
                    "② Reports の試算表／会計等式カードは ripple + pressScale + 下→上の矢印で、タップにより説明を展開／収納" +
                    "（新 hint、alpha effects + 移動／回転 spatial を SpringValue で駆動）。③ 勘定グループカードは Accounts & categories へ" +
                    "遷移し Assets 区までスクロール（accountsOpenAtAccountsSection / focusAccounts）。④ By currency カードは「Rate ›」入口で" +
                    "Rates へ（ripple + pressScale）。⑤ hero／フィルタ banner／その他の表示専用カードは静的のまま"
            ),
            i(
                "新增 3 个四语 key：stats_tap_enlarge、report_trial_hint、report_equation_hint（i18n 430 / used=382）；" +
                    "Stats 新增共享 chart view 工厂（卡片与放大面板同源），Reports 保留 vouchers / recycle 既有 actionTile 行为",
                "Added 3 four-language keys: stats_tap_enlarge, report_trial_hint, report_equation_hint (i18n 430 / used=382); Stats gained " +
                    "shared chart-view factories so card and focus sheet share styling; Reports keeps existing vouchers / recycle actionTile behaviour",
                "4 言語の key を 3 つ追加：stats_tap_enlarge、report_trial_hint、report_equation_hint（i18n 430 / used=382）。" +
                    "Stats はカードと拡大パネルで共有する chart view ファクトリを追加、Reports の vouchers／recycle の既存 actionTile 挙動は維持"
            ),
            i(
                "验证：Stats 点 Money flow 卡 → BottomSheet「Money flow」+ 完整说明；切换 Chord / Radial 再点也分别打开「Accounts × categories」" +
                    "「Spending by weekday」；返回可关。Reports 点 Trial balance → 出现解释文案，再点收起；点 Accounting equation → 出现等式说明；" +
                    "点 Liabilities 账户卡 → Accounts & categories 并滚到 Assets 区（Cash/Assets/WeChat…）；点 By currency → Rates；返回 Reports；无 FATAL",
                "Verified: tapping the Stats Money flow card opens the BottomSheet with title and full description; switching to Chord / Radial and " +
                    "tapping opens 'Accounts × categories' / 'Spending by weekday' respectively; back closes. In Reports, tapping Trial balance shows " +
                    "the explanation and tapping again collapses it; the Accounting equation card shows its equation hint; tapping the Liabilities " +
                    "account card lands on Accounts & categories scrolled to the Assets section (Cash / Assets / WeChat…); By currency opens Rates; " +
                    "back returns to Reports; no FATAL",
                "検証：Stats の Money flow カードをタップすると BottomSheet にタイトルと説明が表示。Chord／Radial に切り替えてタップすると" +
                    "それぞれ「Accounts × categories」「Spending by weekday」が開き、戻るで閉じる。Reports の Trial balance はタップで説明が出て" +
                    "再タップで収納、Accounting equation は等式説明が表示。Liabilities の勘定カードは Accounts & categories の Assets 区" +
                    "（Cash／Assets／WeChat…）までスクロールして表示。By currency は Rates を開き、戻ると Reports。FATAL なし"
            )
        )),
        Entry("3.73", "2026-12-19", listOf(
            i(
                "Home 数字抬头排版：hero「Expenses this month」LabelLarge 14 → TitleMedium 16sp（700 / 满色）；" +
                    "Income / Balance 两块从 LabelMedium 12 提到 LabelLarge 14，label 与 chevron 的 alpha 0.82 → 0.92；" +
                    "英文「Income this month」改为「Income」（月份已在切换条与 hero 说明，不再重复），Balance 保持；" +
                    "用已有 income key，移除未使用的 income_month。金额字号（45 / 22）与布局结构不动。",
                "Home stat labels: hero 'Expenses this month' LabelLarge 14 → TitleMedium 16sp (700 / full color); the Income / Balance " +
                    "tiles move from LabelMedium 12 to LabelLarge 14, with label and chevron alpha 0.82 → 0.92; English 'Income this month' " +
                    "shortens to 'Income' (the month is already in the switcher and the hero label), Balance unchanged; reuses the existing " +
                    "income key and removes the now-unused income_month. Amount sizes (45 / 22) and the layout structure are unchanged",
                "Home の数値見出しのタイポグラフィ：hero「Expenses this month」を LabelLarge 14 → TitleMedium 16sp（700／フルカラー）、" +
                    "Income／Balance タイルは LabelMedium 12 → LabelLarge 14、ラベルと chevron の alpha 0.82 → 0.92。英語「Income this month」は" +
                    "「Income」に短縮（月は切替バーと hero にあるため重複を排除）、Balance はそのまま。既存の income キーを使い、" +
                    "未使用になった income_month を削除。金額サイズ（45／22）とレイアウト構造は変更なし"
            ),
            i(
                "验证：英文 Home 普通态（shots/home-type.png）「Expenses this month」16sp、「Income」「Balance」14sp 单行不截断；" +
                    "点日历 12/16 的日筛选态（shots/home-day.png）「Expenses on Dec 16」「Income on Dec 16」「Balance on Dec 16」均单行、无省略号；" +
                    "i18n 四语 427 key / used=379；金额字号未动",
                "Verified in English: normal Home (shots/home-type.png) shows 'Expenses this month' at 16sp and 'Income' / 'Balance' at 14sp, " +
                    "all single-line without truncation; with the Dec 16 day filter (shots/home-day.png), 'Expenses on Dec 16' / 'Income on Dec 16' / " +
                    "'Balance on Dec 16' all stay single-line with no ellipsis; i18n 427 keys / used=379 across four languages; amount sizes unchanged",
                "英語で検証：通常 Home（shots/home-type.png）は「Expenses this month」16sp、「Income」「Balance」14sp がすべて 1 行で切れなし。" +
                    "カレンダーの 12/16 日フィルタ時（shots/home-day.png）も「Expenses on Dec 16」「Income on Dec 16」「Balance on Dec 16」が" +
                    "1 行・省略なし。i18n は 4 言語 427 キー / used=379、金額サイズは変更なし"
            )
        )),
        Entry("3.72", "2026-12-19", listOf(
            i(
                "B 完成：① HomeCalendar 展开/收起——chevron 用持久 SpringValue（连续点展开/收起保留 rotation 位置与角速度），" +
                    "body 高度走 default spatial SpringValue、内容/遮罩 alpha 走 effects SpringValue，位移跟随 height 的 spatial 进度，" +
                    "bodyAnim + bodyFadeAnim 一起取消；② container transform 的打开/关闭进度改为 SpringValue（关闭 spatial 单条；" +
                    "打开 spatial + effects 两条，onEnd 取消残留 effects）；③ MotionSpec.runSprings 重写为**实时弹簧解算**：" +
                    "所有剩余一次性调用点（dialog / editor keypad / reveal / note / filter / charts 等）不再预采样 + 固定时长，" +
                    "统一由 springSolve 实时计算、位置/速度阈值收敛、单 ValueAnimator 句柄可取消、startDelay 走 Motion.scaled；" +
                    "④ Editor keypad 的 springPress 按视图用 SpringValue，AppBar 淡出也改 SpringValue",
                "B complete: (1) HomeCalendar expand/collapse — chevron uses a persistent SpringValue (rapid toggles preserve rotation " +
                    "value and angular velocity), body height uses a default-spatial SpringValue, content/scrim alpha use effects " +
                    "SpringValues, translation follows the height spring's spatial progress, bodyAnim + bodyFadeAnim cancel together; " +
                    "(2) container-transform open/close progress now uses SpringValue (close: spatial only; open: spatial + effects, " +
                    "onEnd cancels leftover effects); (3) MotionSpec.runSprings is rewritten as a real-time spring solver — every remaining " +
                    "one-shot call site (dialogs, editor keypad/reveal/note, filter, charts…) no longer pre-samples a fixed duration; " +
                    "positions converge by value/velocity thresholds through one cancellable ValueAnimator, startDelay via Motion.scaled; " +
                    "(4) Editor keypad springPress uses a per-view SpringValue and AppBar fade-out is a SpringValue too",
                "B 完了：① HomeCalendar の展開／収納 — chevron は永続 SpringValue（連続切替で rotation の値と角速度を保持）、body 高さは " +
                    "default spatial SpringValue、内容／スクリム alpha は effects SpringValue、移動は height の spatial 進捗に追従、" +
                    "bodyAnim と bodyFadeAnim を一緒に取消。② container transform の開閉進捗を SpringValue に（閉じは spatial のみ、" +
                    "開きは spatial+effects、onEnd で残る effects を取消）。③ MotionSpec.runSprings をリアルタイムスプリング解算に書き換え—" +
                    "残る単発呼び出し（dialog、editor keypad／reveal／note、filter、charts 等）は事前サンプル＋固定時間をやめ、springSolve が" +
                    "リアルタイムに計算、位置／速度閾値で収束、単一 ValueAnimator を取消可能、startDelay は Motion.scaled。④ Editor keypad の " +
                    "springPress はビュー別 SpringValue、AppBar フェードアウトも SpringValue"
            )
        )),
        Entry("3.71", "2026-12-19", listOf(
            i(
                "B 第二阶段：继续把剩余高频路径迁到 SpringValue（value+velocity 实时弹簧、阈值收敛）。" +
                    "① 页面 / tab 切换：FADE_THROUGH 的旧页 alpha、新页 alpha+scale、顶栏 alpha，shared-axis 的旧页位移+alpha、新页位移，" +
                    "全部改为 SpringValue；新增 pageFadeMotion/pageAppBarMotion 并在 cancelPageTransition 一并取消；" +
                    "② nav indicator：选中 pill 的 scale / alpha 改 SpringValue，切换时复位上一个 pill；" +
                    "③ BottomSheet：show / dismiss / 跟手回弹改 SpringValue，拖拽 release 把 VelocityTracker 的 vy 作为初速度传入（先过冲再弹回），" +
                    "onDrag 用 snap 同步位置 / scrim；motion 句柄带 identity 保护",
                "B phase 2: migrated more high-frequency paths to SpringValue (real-time value+velocity spring, threshold settling): " +
                    "(1) page/tab transitions — FADE_THROUGH old alpha, new alpha + scale, app bar alpha; shared-axis old translation + alpha " +
                    "and new translation are all SpringValues; added pageFadeMotion/pageAppBarMotion cancelled in cancelPageTransition; " +
                    "(2) nav indicator — selected pill scale/alpha as SpringValues, previous pill reset on switch; (3) BottomSheet — show / " +
                    "dismiss / drag release use SpringValues; drag release passes VelocityTracker's vy as initial velocity (overshoots then " +
                    "returns), onDrag snaps position/scrim, motion handles are identity-guarded",
                "B 第 2 段階：残る高頻度経路を SpringValue（value+velocity のリアルタイムスプリング、閾値で収束）へ移行。" +
                    "① ページ／タブ遷移：FADE_THROUGH の旧 alpha、新 alpha+scale、トップバー alpha、shared-axis の旧 translation+alpha、" +
                    "新 translation をすべて SpringValue に。pageFadeMotion/pageAppBarMotion を追加し cancelPageTransition で取消。" +
                    "② nav indicator：選択 pill の scale／alpha を SpringValue に、切替時に前の pill をリセット。" +
                    "③ BottomSheet：show／dismiss／ドラッグ解放を SpringValue に。ドラッグ解放では VelocityTracker の vy を初速度として渡し" +
                    "（オーバーシュートして戻る）、onDrag で位置／scrim を snap 同期、motion ハンドルは identity ガード"
            ),
            i(
                "仍未迁移：HomeCalendar 的展开 / 收起（chevron / body / overlay）与 container transform 的进度仍走 runSprings / MotionSpec.spatial；" +
                    "3.71 完成了页面/tab、nav indicator、BottomSheet（以及 3.70 的 FAB 滚动 / press）迁移，不是整个 motion 系统已迁移完",
                "Still on runSprings / MotionSpec.spatial: HomeCalendar expand/collapse (chevron / body / overlay) and the container-transform " +
                    "progress. 3.71 completes page/tab transitions, nav indicator and BottomSheet (plus 3.70's FAB scroll / press); the whole " +
                    "motion system is not migrated yet",
                "未移行：HomeCalendar の展開／収納（chevron / body / overlay）と container transform の進捗は runSprings / MotionSpec.spatial のまま。" +
                    "3.71 でページ／タブ、nav indicator、BottomSheet（および 3.70 の FAB スクロール／押下）の移行が完了。モーション全体の移行完了ではありません"
            )
        )),
        Entry("3.70", "2026-12-19", listOf(
            i(
                "B 第一阶段：新增 SpringValue 实时弹簧（保存 value + velocity，阻尼弹簧带初速度闭式解；" +
                    "再次 animateTo 以当前速度重定向；按位移/速度阈值收敛，30s 线性钟只作时间基、尊重系统动画倍率与减少动态效果）。" +
                    "已迁移可被中断的两条高频路径：① FAB 随滚动收起/放出（translationY 与 alpha 各一条 SpringValue，反向滚动中途 retarget 保留速度）；" +
                    "② 按压反馈 pressScale / pressMorph（scale + 圆角 morph，按住/松手/再按从当前值速度重定向）。" +
                    "同时把 FAB 直接写 alpha 的 container 路径与双弹簧状态对齐（resetFabScroll / hideFabImmediately 用 snap）。",
                "B phase 1: new SpringValue real-time spring (stores value + velocity, closed-form damped spring with initial velocity; " +
                    "calling animateTo again retargets from the current velocity; converges by position / velocity thresholds; a 30s linear " +
                    "clock is only a time base and respects animator scale / reduced motion). Migrated two frequently interrupted paths: " +
                    "(1) FAB scroll hide/show — separate SpringValues for translationY and alpha, reversing scroll mid-flight retargets " +
                    "with carried velocity; (2) pressScale / pressMorph — scale + corner-radius morph, press / release / re-press retarget " +
                    "from current value and velocity. The FAB alpha writes in the container path are kept in sync via snap in " +
                    "resetFabScroll / hideFabImmediately",
                "B 第 1 段階：SpringValue リアルタイムスプリングを追加（value + velocity を保持し、初速度付き減衰スプリングの閉形式解。" +
                    "再度 animateTo すると現在の速度から再ターゲット。変位／速度の閾値で収束し、30 秒の線形クロックは時間基盤のみで" +
                    "アニメーター倍率・視差効果を尊重）。中断されやすい 2 経路を移行：① FAB のスクロール収納／表示（translationY と alpha の " +
                    "SpringValue、途中で逆方向にスクロールしても速度を引き継いで再ターゲット）、② 押下フィードバック pressScale / pressMorph" +
                    "（scale + 角丸 morph、押す／離す／再度押すを現在値と速度から再ターゲット）。container 経路の FAB alpha 直接書き込みは " +
                    "resetFabScroll / hideFabImmediately の snap で同期"
            ),
            i(
                "仍未迁移：页面 / tab 切换、bottom sheet、日历展开、nav indicator 与 container transform 的进度仍走 runSprings（预采样 + 固定时长）；" +
                    "这批是 B 的下一阶段，3.70 不宣称整个 motion 系统已完全状态机化",
                "Still on runSprings (pre-sampled fixed duration): page / tab transitions, bottom sheet, calendar expand, nav indicator, and the " +
                    "container-transform progress. Those are the next B phase; 3.70 does not claim the whole motion system is state-machine driven yet",
                "未移行：ページ／タブ遷移、bottom sheet、カレンダー展開、nav indicator、container transform の進捗は runSprings（事前サンプル + 固定時間）のまま。" +
                    "これらは B の次段階であり、3.70 はモーション系全体が状態機械化されたとは主張しません"
            )
        )),
        Entry("3.69", "2026-12-19", listOf(
            i(
                "container transform 返回不再是空板：把打开记录行时抓下的行快照作为容器里的 incoming 内容，" +
                    "编辑页保持不透明到收拢末段（spatial 0.78→1）才淡出，露出的就是目标行；没有快照的 FAB 路径整块 morph " +
                    "在 0.92→1 淡出交回 FAB。不再出现 c.surface 的纯黑 / 纯白矩形。同时按 M3 官方 Web conversion 表校准 " +
                    "expressive / standard 弹簧时长（spatial fast/default/slow 350/500/650、standard slow 750；effects 150/200/300）",
                "The closing container transform no longer ends on an empty plate: the row snapshot captured when opening the editor is " +
                    "placed inside the container as incoming content; the editor stays opaque until the late spatial 0.78→1 fade so the " +
                    "destination row is revealed. FAB-origin returns fade the whole morph at 0.92→1 back to the FAB. The c.surface " +
                    "black/white rectangle is gone. Also aligned expressive/standard spring durations to the official M3 web conversion " +
                    "table (spatial fast/default/slow 350/500/650, standard slow 750; effects 150/200/300)",
                "戻りの container transform が空の板で終わらないようにしました：編集を開くときに取った行スナップショットを容器内の " +
                    "incoming コンテンツとして置き、編集ページは spatial 0.78→1 の終盤まで不透明のままフェードアウトして目的の行を現します。" +
                    "スナップショットのない FAB 経路は morph 全体を 0.92→1 でフェードさせ FAB に戻します。c.surface の真っ黒／真っ白な" +
                    "矩形は出ません。M3 公式 Web conversion 表に合わせて expressive / standard スプリングの時間も調整しました" +
                    "（spatial fast/default/slow 350/500/650、standard slow 750、effects 150/200/300）"
            ),
            i(
                "返回落点 / 滚动恢复保持 3.66–3.68 的修复：live FAB、lastMorphRect 减 host padding、homeScrollY 恢复；" +
                    "关闭收拢时编辑页到 0.78 才淡出（有行快照时），不再提前露出空底色",
                "Return target and scroll restore keep the 3.66–3.68 fixes: live FAB, host-padding correction for lastMorphRect, " +
                    "homeScrollY restore; with a row snapshot the editor only fades at 0.78 onward, so no empty surface is exposed early",
                "戻りの着地点・スクロール復元は 3.66〜3.68 の修正を維持（live FAB、host padding 補正、homeScrollY 復元）。" +
                    "行スナップショットがあるとき編集ページは 0.78 以降でフェードし、空の面を早く見せません"
            )
        )),
        Entry("3.68", "2026-12-19", listOf(
            i(
                "修复「点一条 entry 编辑后返回」的两个问题：① 落点总是第一条（Home 返回时重建在顶部，而 lastMorphRect 记的是滚动后的屏幕坐标，" +
                    "顶部那个位置正好是第一条）；② 滚动位置丢失、从头开始。现在打开编辑页时记住 homeScrollY，返回（container 关闭）或保存" +
                    "（showPage(0)）重建 Home 时恢复同一滚动位置、AppBar 高度和 FAB 收起态；落点自然回到刚才点的那一行。" +
                    "普通切 tab / 换月 / 筛选仍从顶部开始；恢复滚动后 FAB 直接停在收起态，不会重新露出或滑走；从编辑返回不再重播列表 stagger",
                "Fixed two issues when tapping an entry, editing, and returning: (1) the landing always pointed at the first entry, because the " +
                    "rebuilt Home started at the top while lastMorphRect held the screen rect from the scrolled position; (2) the scroll " +
                    "position was lost. openEditor now remembers homeScrollY, and Home restores that scroll offset, app bar height and " +
                    "FAB-hidden state after both container-transform close and save's showPage(0); the morph therefore lands on the row " +
                    "that was tapped. Normal tab switches / month changes / filters still start at the top; after restore the FAB stays " +
                    "hidden instead of popping up or sliding away, and the list stagger does not replay when returning from the editor",
                "エントリーをタップして編集し戻るときの 2 つの問題を修正：① 着地点がいつも最初の行になる（Home を再構築すると先頭から" +
                    "始まる一方、lastMorphRect はスクロール後の画面座標を保持しており、先頭のその位置に当たっていた）。② スクロール位置が" +
                    "失われ先頭に戻る。openEditor で homeScrollY を記録し、container 閉鎖・保存後の showPage(0) のどちらでも Home 再構築時に" +
                    "同じスクロール位置・AppBar 高さ・FAB の収納状態を復元するので、morph はタップした行へ戻ります。" +
                    "通常のタブ切替・月変更・フィルターは従来どおり先頭から。復元後 FAB は収納状態のまま再表示・スライドせず、" +
                    "編集から戻ったときリストのスタッガーは再生されません"
            ),
            i(
                "实现：MainActivity 增 homeScrollY / homeScrollRestoreY；RightPane.openEditor 在手机路径记下 homeScrollY；HomeView 用 " +
                    "OnLayoutChange 在首次布局后 scrollTo，并 applyAppBarHeight；恢复在滚动位置时 FAB 用 hideFabImmediately 直接收好；" +
                    "morph 收尾按 hideFabAtEnd 决定是否 resetFabScroll，收拢期间滚动监听不再调用 setFabScrolled 抢 FAB",
                "Implementation: MainActivity gains homeScrollY / homeScrollRestoreY; RightPane.openEditor records homeScrollY on the " +
                    "phone path; HomeView scrolls to it after the first layout via OnLayoutChange and applies the app bar height; when the " +
                    "restored position is scrolled, hideFabImmediately parks the FAB; the morph end chooses resetFabScroll vs hide based " +
                    "on hideFabAtEnd, and the scroll listener no longer calls setFabScrolled during the transform",
                "実装：MainActivity に homeScrollY / homeScrollRestoreY を追加。RightPane.openEditor がスマホ経路で homeScrollY を記録し、" +
                    "HomeView は初回レイアウト後に OnLayoutChange で scrollTo して AppBar 高さを適用。スクロール位置を復元した場合は " +
                    "hideFabImmediately で FAB を収納。morph 終了時は hideFabAtEnd で resetFabScroll か非表示かを選び、収縮中はスクロール監視から" +
                    "setFabScrolled を呼びません"
            )
        )),
        Entry("3.67", "2026-12-19", listOf(
            i(
                "真正修复返回落点偏移：MorphContainer 是 host 的子视图，而 host 顶 padding = 状态栏 inset（本机约 135px）；" +
                    "rectInHost() 算的是 host 窗口坐标，直接喂给 setMorph 会让整个裁剪矩形下移一个状态栏高度——返回最后的黑块停在 FAB 下方" +
                    "（FAB y=2217–2384，黑块 y≈2352–2519），前进起点也同样偏下。现在按 host.paddingLeft/Top 把 fullRect / start / target " +
                    "换算成 MorphContainer 本地坐标再 setMorph（target host y=2217–2384 映射回屏幕即 2217–2384），前进 / 返回两个方向一起修；" +
                    "轨道模式的 rail 左 padding 同样减掉。保留 3.66 的 live FAB 落点与返回时序",
                "Actually fixed the return landing offset: MorphContainer is a child of host, and host's top padding is the status-bar inset " +
                    "(about 135px here), while rectInHost() returns host-window coordinates. Feeding those straight into setMorph shifted every " +
                    "clip rect down by one status bar — the final return black plate sat below the FAB (FAB y=2217–2384, plate y≈2352–2519), " +
                    "and the forward origin was equally low. fullRect / start / target are now converted into MorphContainer-local coordinates " +
                    "by subtracting host.paddingLeft/Top before setMorph (host target y=2217–2384 lands at screen y=2217–2384); both directions " +
                    "are fixed, and the rail's left padding is subtracted too. The 3.66 live-FAB target and return timing stay",
                "戻りの着地ずれを本当に修正：MorphContainer は host の子で、host の上 padding はステータスバーの inset（この端末で約 135px）。" +
                    "rectInHost() は host ウィンドウ座標を返すのに、そのまま setMorph に渡していたため、クリップ矩形全体がステータスバー1つ分" +
                    "下へずれていました——返りの最後の黒い板は FAB の下（FAB y=2217–2384、板 y≈2352–2519）に止まり、進む方向の起点も" +
                    "同じだけ下がっていました。fullRect / start / target を host.paddingLeft/Top で MorphContainer ローカル座標へ直してから" +
                    "setMorph します（host の target y=2217–2384 が画面上でも 2217–2384）。進む・戻る両方向を修正し、レールの左 padding も" +
                    "差し引きます。3.66 の live FAB 着地点と戻りのタイミングは維持しています"
            )
        )),
        Entry("3.66", "2026-12-19", listOf(
            i(
                "修复返回容器变换落在 stale FAB：打开编辑页时把 FAB 位置存进 lastMorphRect；若当时 FAB 正处于滚动收起的位移（下滑后马上点 FAB），" +
                    "返回会朝偏下的旧矩形收拢，停在 FAB 下方。现在记录 lastMorphFromFab：关闭前先复位 FAB 的滚动位移，再用当前真实 FAB 矩形作终点；" +
                    "实测打开 origin y=2418–2585（ty=201）、关闭前 ty=238，旧 saved y=2418–2585，live y=2217–2384 → target y=2217–2384。" +
                    "从记录行打开的仍回到原行；前进方向仍从实际点击的 FAB 出发",
                "Fixed the return container transform landing on a stale FAB: opening the editor saved the FAB rect into lastMorphRect; " +
                    "if the FAB was still translated by the scroll-hide animation (tap it right after scrolling), the return morphed toward " +
                    "that lower saved rect and stopped below the FAB. lastMorphFromFab now records a FAB origin; before closing we reset the " +
                    "FAB scroll offset and use the current live FAB rect as the target. Measured: open origin y=2418–2585 (ty=201), " +
                    "pre-close ty=238, old saved y=2418–2585, live y=2217–2384 → target y=2217–2384. Row-opened edits still return to the " +
                    "saved row; the forward transform still starts from the FAB as actually tapped",
                "戻りの container transform が古い FAB 位置に着地する問題を修正：編集ページを開くとき lastMorphRect に FAB の矩形を保存していましたが、" +
                    "FAB がスクロールで収まる途中（スクロール直後に FAB をタップ）だと、その下寄りの古い矩形へ収縮し FAB の下で止まっていました。" +
                    "lastMorphFromFab を記録し、閉じる前に FAB のスクロール移動をリセットして現在の FAB の実矩形を終点にします。" +
                    "実測：開くとき origin y=2418–2585（ty=201）、閉じる前 ty=238、旧 saved y=2418–2585、live y=2217–2384 → target y=2217–2384。" +
                    "行から開いた編集は従来どおり元の行へ戻り、進む方向は実際にタップした FAB から始まります"
            ),
            i(
                "修复 New Record → Home 的 container transform 时序（3.57 弹簧化后回归）：" +
                    "① 编辑页收拢期间保持不透明（原来 alpha 用 fast effects 马上变透明，Home 会从裁剪矩形里透出来、重影）；" +
                    "② FAB 等 spatial 进度 0.80→1 才淡入（原来 fast effects 一开始就出现，浮在编辑页键盘的 = 键上）；" +
                    "③ Home 顶栏先隐藏，裁剪越过顶栏后再随 spatial 淡入（原来 Kioku Ledger 立刻盖住编辑页的 New record 顶栏）；" +
                    "④ morph 收拢期间 Home 列表行跳过 stagger 入场，不再返回后整列记录重新淡入上浮",
                "Fixed the New Record → Home container-transform timing regression from the 3.57 spring rewrite: " +
                    "(1) the editor stays opaque while it shrinks — its alpha previously used fast effects and turned " +
                    "transparent immediately, letting Home ghost through the clip rectangle; (2) the FAB now fades in only " +
                    "at spatial 0.80→1 instead of floating over the editor's = key from the start; (3) the Home app bar starts " +
                    "hidden and fades with spatial progress once the clip clears the top, rather than Kioku Ledger instantly " +
                    "covering New record; (4) Home's row stagger entrance is skipped during the morph, so the list no longer " +
                    "re-fades and rises after returning",
                "New Record → Home の container transform のタイミングを修正（3.57 のスプリング化で戻った問題）：" +
                    "① 編集ページは収まる間ずっと不透明のまま（これまでは fast effects ですぐ透明になり、Home がクリップから透けて二重写しに）；" +
                    "② FAB は spatial 0.80→1 でようやくフェードイン（以前は最初から編集ページの = キーの上に浮いていた）；" +
                    "③ Home のトップバーは隠しておき、クリップが上を越えてから spatial でフェードイン（Kioku Ledger が " +
                    "New record をすぐ覆っていた）；④ モーフ収束中は Home の行スタッガー入場をスキップし、戻った後にリストが再び" +
                    "フェードアップしないようにしました"
            )
        )),
        Entry("3.65", "2026-12-19", listOf(
            i(
                "四个主 hero 改成「紧凑左栈 + 右上浮盘」（Home / Stats / Reports / Backups）：标签 → 8dp → 金额，不再让 56dp 品牌圆盘撑起标签行；圆盘改为浮在右上角（顶 16dp / 右 24dp），标签和金额右侧留 68dp 防撞。" +
                    "Home：标签到卡顶 37→16dp、标签到金额 29→8dp、金额底到卡底 24dp，hero 高 143→101dp，金额及后续内容上移约 50dp；外层 top margin 20→12dp 回到常规间距。" +
                    "Stats / Reports / Backups 同款 hero 一并统一，日期 / 日均面板 / 公式 chip / 账本行位置不变",
                "All four primary heroes now use a compact left stack with a floating top-right orb (Home, Stats, Reports, Backups): " +
                    "label → 8dp → amount, and the 56dp brand orb no longer sets the label row height. The orb floats at the top " +
                    "right (16dp top / 24dp right), and label / amount reserve 68dp on the right so they never collide with it. " +
                    "Home: label-to-top 37→16dp, label-to-amount 29→8dp, amount-to-bottom stays 24dp, hero height 143→101dp; " +
                    "the amount and following content move up about 50dp. The outer top margin returns to the normal 12dp. " +
                    "Stats / Reports / Backups adopt the same hero; the date line, metrics panel, formula chip and book line stay intact",
                "4 つのメインヒーローを「左のコンパクト縦積み＋右上の浮かぶ円盤」に統一しました（Home / Stats / Reports / Backups）。" +
                    "ラベル → 8dp → 金額とし、56dp のブランド円盤がラベル行の高さを決めないようにします。円盤は右上に浮かせ" +
                    "（上 16dp / 右 24dp）、ラベルと金額の右には 68dp を確保して衝突を防ぎます。Home はラベルから上端 37→16dp、" +
                    "ラベルから金額 29→8dp、金額から下端は 24dp のまま、ヒーロー高 143→101dp で金額以降が約 50dp 上がります。" +
                    "外側の上マージンは通常の 12dp に戻しました。Stats / Reports / Backups も同じヒーローに揃え、" +
                    "日付行・平均パネル・数式チップ・ブック行はそのままです"
            ),
            i(
                "Home 支出 / 收入选择态、预算圆钮与点击区域保留：圆钮仍浮在右上、仍是 56dp 可点；标签行带勾时右侧仍够放。" +
                    "Hero 金额、日期等与圆盘的水平避让统一用 Size.heroOrb + Space.m；金额仍走 autoAmountTxt / autoAmount 自动缩字",
                "Home expense / income selection, budget orb and tap targets are preserved: the orb still floats at the top right " +
                    "and remains a 56dp target, and the label row still fits its check mark. Amounts and secondary rows avoid the orb " +
                    "with Size.heroOrb + Space.m; amounts keep autoAmountTxt / autoAmount auto-sizing",
                "Home の支出／収入選択、予算ボタン、タップ領域は維持しています。円盤は右上に浮かび 56dp のタップ領域のまま、" +
                    "チェック付きのラベル行も収まります。金額などと円盤の間隔は Size.heroOrb + Space.m で統一し、" +
                    "金額は従来どおり autoAmountTxt / autoAmount で自動縮小します"
            )
        )),
        Entry("3.64", "2026-12-19", listOf(
            i(
                "Chord 图不再用圆心色板压住丝带：去掉圆心的 Total 圆盘，丝带从中间完整穿过；Total 移到卡片标题行右侧的 tonal 胶囊里",
                "The Chord chart no longer covers its ribbons with a centre plate: the centre Total disc is gone and ribbons " +
                    "run through uninterrupted; Total moves to a tonal pill on the right of the card title row",
                "Chord 図の中央にあった Total の円盤をやめ、リボンが中央をそのまま通るようにしました。Total はカード見出し行右側の " +
                    "tonal ピルへ移動しています"
            ),
            i(
                "按反馈调整 Home「Expenses this month」hero：撤回「标签 / 圆盘顶端对齐」，恢复标签与 56dp 圆盘垂直居中。" +
                    "只把 Home 卡片顶边下移 8dp——顶部 padding 24→16dp、卡片外层 top margin 12→20dp——标签 / 圆盘 / 金额的屏幕位置不动" +
                    "（±1px）；hero 高度 150→142dp，标签到卡片顶边 44→36dp。Stats / Reports / Backups 恢复原布局",
                "Adjusted the Home Expenses hero after feedback: the top-aligned label/orb experiment is reverted and the label is " +
                    "vertically centred with the 56dp orb again. Only the Home card's top edge moves down 8dp — top padding 24→16dp " +
                    "and outer top margin 12→20dp — so the label, orb and amount stay put (±1px). The hero height drops from 150dp " +
                    "to 142dp and the label-to-top gap from 44dp to 36dp. Stats / Reports / Backups return to their previous layout",
                "フィードバックを受けて Home の「Expenses this month」hero を調整しました。ラベルと円盤の上端揃えを撤回し、" +
                    "56dp の円盤と垂直中央揃えに戻しています。Home カードの上端だけを 8dp 下げるため、上 padding 24→16dp・" +
                    "カード外側の上 margin 12→20dp とし、ラベル・円盤・金額の画面上の位置は変えません（±1px）。" +
                    "hero は 150→142dp、見出しからカード上端は 44→36dp。Stats / Reports / Backups は元のレイアウトに戻します"
            )
        )),
        Entry("3.63", "2026-12-19", listOf(
            i(
                "统计页新增「更多视角」：Sankey（账户 → 分类资金流向）、Chord（账户 × 分类弦图）、" +
                    "Heatmap（星期 × 分类支出热力图）、Radial Bar（周一到周日七圈径向柱）。四张图用 M3E connected group " +
                    "在卡片内切换，不把统计页拉成长页；选中项存在 Activity，换周期 / 筛选 / 切页回来仍保留",
                "Stats gains a new More views section: Sankey (account → category money flow), Chord (accounts × categories " +
                    "on a circle), Heatmap (weekday × category spending) and Radial Bar (seven rings for Mon–Sun). A M3E " +
                    "connected group switches between them in place instead of stretching the page; the selected view lives " +
                    "on the Activity and survives period / filter / page changes",
                "統計ページに「もっと見る」を追加しました。Sankey（口座→科目の資金の流れ）、Chord（口座×科目の弦図）、" +
                    "Heatmap（曜日×科目の支出ヒートマップ）、Radial Bar（月〜日の 7 本のリング）を、M3E の " +
                    "connected group でその場で切り替えます。選択は Activity に保持され、期間・フィルタ・ページ移動後も残ります"
            ),
            i(
                "四张图全部用原生 Canvas 自绘、随深浅色 / 动态色走 M3 颜色角色，并接入现有弹簧 reveal。" +
                    "Sankey / Chord 只画「纯支出凭证」（借费用、贷资产/负债/权益）的付款账户 → 分类流，按金额取 top 来源/目标 + Other，" +
                    "金额精确守恒；Heatmap 取 top 4 分类 + Other 的星期分布并写格内紧凑金额；Radial 的七圈按峰值日归一，" +
                    "中心显示峰值星期、占比与合计。每张图带说明、图例与空状态",
                "All four charts are hand-drawn on Canvas, follow M3 colour roles in light / dark / dynamic colour and plug " +
                    "into the existing spring reveal. Sankey / Chord show payment-account → category flows from pure expense " +
                    "vouchers (expense debits, asset/liability/equity credits), with top sources/targets plus Other and exact " +
                    "amount conservation. Heatmap shows weekday × category (top four + Other) with compact in-cell amounts. " +
                    "Radial normalizes seven Mon–Sun rings to the peak day and shows the peak weekday, share and total in the " +
                    "centre. Every chart has a caption, legend and empty state",
                "4 つの図はすべて Canvas で自前描画し、ライト／ダーク／動的カラーに追従、既存のスプリング reveal にも対応。" +
                    "Sankey / Chord は「純粋な支出仕訳」（費用を借方、資産・負債・純資産を貸方）の支払口座→科目フローを、" +
                    "上位の口座・科目＋その他にまとめて金額を厳密に保って表示。Heatmap は上位 4 科目＋その他の曜日分布を" +
                    "濃淡と簡潔な金額で表示。Radial は 7 本のリングを最大の曜日に合わせ、中央にピーク曜日・割合・合計を出します"
            )
        )),
        Entry("3.62", "2026-12-19", listOf(
            i(
                "新增多腿分录（拆分为多腿）：默认单腿表单不变，入口藏在记账页「更多 → 拆分为多腿」。" +
                    "每腿可选科目 / 账户、金额、借 / 贷；外币腿可单独填原币金额与汇率；可动态加行 / 删行，" +
                    "借方合计、贷方合计与差额实时校验，借贷不平 / 缺科目 / 缺金额 / 缺汇率时保存禁用并就地提示。" +
                    "工资分账户、消费拆分类、货基申购赎回带收益、多币种换汇带汇兑损益都能直接记；可无损还原时还能切回单腿",
                "Added split entries: the default single-leg form is unchanged, with the entry point tucked under " +
                    "More → Split into multiple legs. Each leg has an account, an amount and debit/credit; foreign legs " +
                    "carry their own original amount and rate. Add or remove legs dynamically; debit/credit totals and " +
                    "the difference update live, and Save stays disabled with an inline message until accounts, amounts, " +
                    "rates and the balance are valid. Salary split across accounts, split expenses, fund purchases / " +
                    "redemptions with gains and FX exchanges with gain/loss all work; convertible entries can switch back " +
                    "to a single leg",
                "複数行の仕訳（分割仕訳）を追加しました。通常の単一行フォームはそのまま、入口は記帳画面の" +
                    "「その他 → 複数行に分割」にあります。各行で勘定科目／口座、金額、借方／貸方を指定でき、外貨行は" +
                    "独自の外貨金額とレートを持てます。行の追加・削除ができ、借方合計・貸方合計・差額をリアルタイムに" +
                    "検証。科目・金額・レート・貸借のいずれかが不正な間は保存を無効にし、その場で案内します。" +
                    "給与の複数口座振込、支出の科目分割、投資信託の購入・解約と利益、為替両替と為替差損益を記録できます"
            ),
            i(
                "多腿凭证的列表 / 统计 / 详情 / 编辑口径补齐：一条多腿凭证仍只占首页一行，金额按全部损益腿合计，" +
                    "拆分类按各损益腿分别进入统计与预算；首页显示「拆分 · N 项」与科目名，详情列出每一腿的借贷方向、" +
                    "本位币金额与外币原币。编辑已有 3+ 腿或非标准 2 腿凭证会直接进多腿编辑器，不再被单腿表单截断；" +
                    "同时修复单腿外币凭证编辑时金额误显示为本位币的问题",
                "Multi-leg entries now project correctly into lists, stats, details and editing: one voucher stays one " +
                    "Home row, its amount is the sum of all P&L legs, and split categories feed stats and budgets per leg. " +
                    "Home shows »Split · N categories« plus the category names, while details list every leg with its " +
                    "debit/credit side, base amount and original foreign amount. Editing existing 3+ leg or non-standard " +
                    "two-leg vouchers opens the split editor instead of truncating them; editing a single-leg FX voucher " +
                    "now shows its original-currency amount instead of the converted base amount",
                "複数行仕訳をホーム一覧・統計・詳細・編集に正しく反映しました。1 枚の仕訳はホームで 1 行のまま、" +
                    "金額はすべての損益行の合計、分割科目は行ごとに統計・予算へ計上されます。ホームには「分割 · N 科目」と" +
                    "科目名を表示し、詳細では各行の借方／貸方、基準通貨額、外貨の元金額を並べます。既存の 3 行以上または" +
                    "非標準の 2 行仕訳を開くと分割エディタに入り、切り捨てられません。単一行の外貨仕訳を編集するとき" +
                    "金額が基準通貨額で表示される不具合も修正しました"
            )
        )),
        Entry("3.61", "2026-12-19", listOf(
            i(
                "首页日历收起态的上下留白对齐：没有金额的锚点周不再空占 16dp 金额槽，日号在 40dp 触达格里垂直居中，" +
                    "上边界→表头、表头→日期、日期→下边界都改为 12dp；有金额的周仍显示金额，上下各留 8dp。两种形态总高同为 84dp",
                "Balanced the collapsed Home calendar vertically: when the anchor week has no daily amounts, it no longer " +
                    "reserves an empty 16dp amount slot. The dates center within the 40dp touch cell, giving 12dp above the " +
                    "weekday header, 12dp between header and dates, and 12dp below the dates. Weeks with amounts keep the " +
                    "amount row with 8dp top and bottom. Both states are 84dp tall",
                "ホームのカレンダーを閉じた状態の上下余白を揃えました。金額のない基準週では空の 16dp 金額スロットを" +
                    "占わず、40dp のタップ領域の中で日付を上下中央に配置。上端→曜日見出し、見出し→日付、日付→下端を" +
                    "すべて 12dp にしました。金額のある週は金額行を残し上下 8dp。どちらも全体の高さは 84dp です"
            )
        )),
        Entry("3.60", "2026-12-19", listOf(
            i(
                "首页日历收起时补上星期表头（日 / 一 / … / 六），单周不再是一排没有上下文的日期；收起态与展开态用同一套 M3E 容器",
                "The collapsed Home calendar now keeps the weekday header, so a single week no longer reads as a row of dates " +
                    "without context; collapsed and expanded states share the same M3E container",
                "ホームのカレンダーを閉じた状態にも曜日見出しを残し、文脈のない数字の列に見えないようにしました。閉じた状態と" +
                    "開いた状態が同じ M3E コンテナを使います"
            ),
            i(
                "修好日历收起动画：不再把整月内容一路卷到一行、结束时突然跳到锚点周；现在用不透明色板淡入「星期表头 + 锚点周」，" +
                    "同时把展开内容用 spatial 弹簧卷起，收尾同帧替换，不再重影 / 跳变；快速连点展开收起也稳定",
                "Fixed the calendar collapse animation: the month no longer squeezes down to one row and then jumps to the " +
                    "anchor week. An opaque plate now fades in the weekday header + anchor week while the expanded content " +
                    "folds with a spatial spring, and the final swap happens in the same frame — no ghosting or jumping. " +
                    "Rapid expand/collapse taps are stable too",
                "カレンダーを閉じる動きを修正しました。月全体を一行まで縮めてから急に基準の週へ切り替わるのをやめ、" +
                    "不透明な色板の上で曜日見出し＋基準の週をフェードインさせながら、展開内容を spatial スプリングで" +
                    "畳みます。最後は同じフレームで入れ替えるので残像や飛びがなく、素早い連続タップでも安定します"
            )
        )),
        Entry("3.59", "2026-12-19", listOf(
            i(
                "汇率对话框重做：现在可以二选一——「填写汇率」或「填写本位币金额」。" +
                    "填本位币金额会自动反推折算汇率；填汇率会实时预览「外币金额 → 本位币」。" +
                    "切换选项不会丢掉原有汇率精度，非法输入会在对话框内提示、不关闭",
                "The exchange-rate dialog now offers two ways to enter it: enter the rate, or enter the base-currency " +
                    "amount. Entering the base amount derives the implied rate; entering the rate previews the foreign → base " +
                    "conversion live. Switching modes keeps the original rate precision, and invalid input is shown inline " +
                    "without closing the dialog",
                "為替レートのダイアログを作り直しました。「レートを入力」か「基準通貨の金額を入力」を選べます。" +
                    "基準額を入れると換算レートを自動計算し、レートを入れると外貨→基準通貨をリアルタイム表示。" +
                    "切り替えても元のレート精度を保ち、不正な入力はダイアログ内に表示して閉じません"
            ),
            i(
                "修好编辑页显示：在记账页打开汇率 / 新建标签 / 新增维度 / 选择时刻时，先收起内置键盘再弹系统输入法，" +
                    "不再出现「两套键盘 + Save 被顶到状态栏」；保存汇率改为原地更新汇率行与折算参考值，不再整页重建，避免 IME 未收起时的错位",
                "Fixed the editor display: before a rate / new-tag / new-dimension / time dialog opens, the built-in keypad " +
                    "now yields to the system IME instead of stacking two keyboards (and pushing Save under the status bar). " +
                    "Saving a rate updates the rate row and conversion hint in place instead of rebuilding the page while the " +
                    "IME is still closing",
                "記帳画面の表示を修正しました。為替レート・新しいタグ・新しい項目・時刻のダイアログを開くときは、" +
                    "内蔵キーパッドを引っ込めてからシステム入力法を出すようにし、キーボード二重表示と Save が " +
                    "ステータスバーに押し上げられる問題を解消。レート保存は画面全体を作り直さず、その場で行と換算表示を更新します"
            )
        )),
        Entry("3.58", "2026-12-19", listOf(
            i(
                "修复输入框塌成一条线：新建 / 重命名账本、汇率、周期规则、筛选搜索与账户 / 科目重命名的文本框修复为 56dp 的 M3E 胶囊字段" +
                    "（先设 minHeight 再 setSingleLine(true) 会被 setLines(1) 重置，顺序已改）",
                "Fixed collapsed input fields: New / Rename book, exchange rates, recurring rules, filter search and account / " +
                    "category rename fields are 56dp M3E pills again. Setting minHeight before setSingleLine(true) got reset " +
                    "by setLines(1); the ordering is corrected",
                "入力欄が一行に潰れる不具合を修正しました。新しい帳簿／名前の変更、為替レート、定期記帳、フィルタ検索、" +
                    "口座・科目の名前変更の入力欄を 56dp の M3E ピルに戻しました（minHeight の後に setSingleLine(true) を呼ぶと " +
                    "setLines(1) で上書きされるため、順序を修正）"
            ),
            i(
                "修复切页时旧页面残留叠加：页面过渡改为跟踪当前 pageView、新跳转前清理旧动画与旧页，fade-through 新页补上不透明底；" +
                    "Reports→Settings 以及快速连点多个 tab 都只保留目标页，返回也不再留下僵尸页",
                "Fixed stale pages piling up during navigation: transitions now track the current pageView, cancel the previous " +
                    "animation and remove leftover pages before starting a new transition, and fade-through gives the incoming " +
                    "page an opaque surface. Reports→Settings and rapid tab switching now leave only the target page, and back " +
                    "navigation no longer leaves zombie pages",
                "画面切り替え時に古い画面が重なって残る不具合を修正しました。現在の pageView を追跡し、新しい遷移の前に古い " +
                    "アニメーションと残った画面を片付け、フェードスルーの新しい画面に不透明な背景を付けました。レポート→設定や " +
                    "タブの素早い連続切り替えでも目的の画面だけが残り、戻る操作でも古い画面が残りません"
            )
        )),
        Entry("3.57", "2026-12-19", listOf(
            i(
                "整个 App 按 M3 Expressive 重构：首页、统计、记账、设置与所有二级页改用同一套设计系统——每屏一个主结论、" +
                    "非对称 hero、28dp 分组卡 + 内嵌面板、分段列表、connected button group、M3E chips 与 full-round 输入框；" +
                    "图标全部换成 Material Symbols Rounded，并修正一个图标兼职多个概念的问题",
                "The whole app now follows Material 3 Expressive: Home, Stats, Editor, Settings and every secondary page share " +
                    "one design system — one main conclusion per screen, asymmetric hero cards, 28dp groups with inset panels, " +
                    "segmented lists, connected button groups, M3E chips and full-round fields. All icons are now Material " +
                    "Symbols Rounded with clear, one-concept-per-icon semantics",
                "アプリ全体を Material 3 Expressive に沿って再構築しました。ホーム・統計・記帳・設定とすべての下位画面が " +
                    "同じデザインシステムを使います：1 画面に 1 つの主結論、非対称ヒーロー、28dp のグループとインセット " +
                    "パネル、セグメントリスト、連結ボタングループ、M3E チップ、全円の入力欄。アイコンはすべて Material " +
                    "Symbols Rounded に統一し、1 つのアイコンの使い回しも解消しました"
            ),
            i(
                "动效改为物理弹簧：新增 M3E spring 令牌（spatial / effects 分开，过冲与不过冲各司其职），" +
                    "页面切换、Dialog、BottomSheet、键盘、导航、FAB（含圆角形变）与列表进入全部迁移；旧 cubic-bezier / " +
                    "固定时长令牌已删除",
                "Motion is now physics-based: new M3E spring tokens drive spatial and effects separately (overshoot where " +
                    "appropriate, never for opacity). Page transitions, dialogs, bottom sheets, the keypad, navigation, the FAB " +
                    "(including its corner morph) and list entrances all use them. The old cubic-bezier / fixed-duration " +
                    "tokens are gone",
                "動きを物理スプリングに刷新しました。spatial と effects を分けた M3E スプリングトークンを導入し、" +
                    "画面遷移・ダイアログ・ボトムシート・キーパッド・ナビゲーション・FAB（角丸の形の変化を含む）・" +
                    "リストの登場をすべて移行。旧 cubic-bezier／固定時間のトークンは削除しました"
            ),
            i(
                "品牌细节：新的 Kioku Drop（一滴 · 二重波）应用图标与动态色品牌标记；关于页写「kioku-no-minamo · 記憶の水面」，" +
                    "GitHub 外链换专属图标；小组件、空状态与报表也呼应水面母题",
                "New brand details: the Kioku Drop app icon (one bead, two ripples) and a dynamic-color brand mark; About now " +
                    "says “kioku-no-minamo · 記憶の水面”, GitHub has its own external-link icon, and the widget, empty states " +
                    "and reports echo the water-surface motif",
                "新しいブランドの細部：Kioku Drop（一滴と二重波）のアプリアイコンとダイナミックカラーのブランドマーク。" +
                    "アプリについて に「kioku-no-minamo · 記憶の水面」を記載し、GitHub には専用の外部リンクアイコンを用意。" +
                    "ウィジェット・空の状態・レポートにも水面のモチーフを添えました"
            ),
            i(
                "加入 MIT License 与第三方许可（Roboto / Material Symbols = Apache-2.0，Noto = SIL OFL 1.1）；" +
                    "重写 README / HANDOFF / 设计规范 / 文案规范，清掉过时版本表与旧限制",
                "Added the MIT License and bundled-asset notices (Roboto / Material Symbols: Apache-2.0; Noto: SIL OFL 1.1); " +
                    "rewrote README, HANDOFF, the M3E design spec and copy style, removing the stale release table and " +
                    "outdated limitations",
                "MIT ライセンスと同梱素材のライセンス表記（Roboto／Material Symbols は Apache-2.0、Noto は SIL OFL 1.1）を追加。" +
                    "README・HANDOFF・デザイン仕様・文章スタイルを書き直し、古いバージョン表と過去の制限事項を整理しました"
            )
        )),
        Entry("3.56", "2026-12-19", listOf(
            i(
                "报表页按 M3 Expressive 重做：净资产变成非对称大圆角主卡，试算平衡 / 会计等式改成自成一体的 tonal 体检卡，" +
                    "账户余额用「大号小计 + 下沉明细」分组，凭证与回收站收成两张 tonal 工具卡；设置 → 关于改成品牌卡，" +
                    "GitHub 不再是突兀的 URL 行，而是和更新日志并排的操作按钮",
                "Reports redesigned around Material 3 Expressive: net assets is now an asymmetric hero, trial balance and " +
                    "the accounting equation are self-titled tonal check cards, account balances use bold subtotals with " +
                    "inset detail panels, and vouchers/recycle bin become tonal action tiles. About is now a brand card, " +
                    "with GitHub as a deliberate action beside Changelog instead of a stray URL row",
                "レポート画面を Material 3 Expressive に沿って再設計しました。純資産は非対称の大きな角丸ヒーロー、" +
                    "試算表と会計等式は独自のトーン付きチェックカード、口座残高は大きな小計＋インセット明細、" +
                    "仕訳とゴミ箱はトーン付きのアクションダイルに整理。設定 → このアプリはブランドカードになり、" +
                    "GitHub は更新履歴と並ぶ操作ボタンになりました"
            )
        )),
        Entry("3.55", "2026-12-19", listOf(
            i(
                "科目支持自定义排序与隐藏：在「账户与科目」里上移 / 下移，隐藏只影响选择（历史记录、预算和报表不变）；" +
                    "编辑旧凭证时保留原来的隐藏科目和付款账户，预算 / 周期选择器也按新顺序显示；顺手修了自建科目编辑时分类回落成「其他」的隐患",
                "Categories can now be reordered and hidden under Accounts & categories. Hiding only affects pickers — " +
                    "history, budgets and reports are unchanged. Editing an old entry now keeps its hidden category and " +
                    "payment account, and the budget/recurring pickers follow the new order. Also fixed custom categories " +
                    "falling back to “Other” when edited",
                "科目の並べ替えと非表示に対応しました。「アカウントと科目」で上下に移動でき、非表示は選択肢だけに影響します" +
                    "（履歴・予算・レポートは変わりません）。過去の仕訳を編集しても非表示の科目と支払口座を保持し、" +
                    "予算・定期記帳の選択肢も新しい順序に従います。自作科目の編集時に「その他」へ戻ってしまう問題も修正しました"
            )
        )),
        Entry("3.54", "2026-12-19", listOf(
            i(
                "新增桌面小组件：本月支出 + 预算进度（3×2，可缩放，浅色 / 深色与动态取色，四语跟随 App 语言）；" +
                    "与首页共用同一套预算口径，点小组件直接回 App；顺手修了日语界面仍显示旧应用名「コインブック」的遗留",
                "New home-screen widget: this month's spending and budget progress (3×2, resizable, light/dark " +
                    "with dynamic color, all four app languages). It shares the home screen's budget logic and " +
                    "opens the app on tap. Also fixed the Japanese UI still showing the old app name after the rename",
                "ホーム画面ウィジェットを追加：今月の支出と予算の進捗（3×2・サイズ変更可・ライト／ダークと " +
                    "ダイナミックカラー対応・アプリの 4 言語に追従）。ホーム画面と同じ予算計算を使い、タップで " +
                    "アプリを開きます。日本語 UI に残っていた旧アプリ名「コインブック」も修正しました"
            )
        )),
        Entry("3.53", "2026-12-19", listOf(
            i(
                "项目改名为 Kioku Ledger（包名 com.kiokunominamo.ledger）；修好点 Optional note 时输入法盖住备注和 Save 的毛病；" +
                    "设置 → 关于里加了 GitHub 链接",
                "The project is now Kioku Ledger (package com.kiokunominamo.ledger); fixed the keyboard " +
                    "covering the note field and Save button when Optional note is tapped; added a GitHub " +
                    "link under Settings → About",
                "プロジェクト名を Kioku Ledger（パッケージ com.kiokunominamo.ledger）に変更しました。" +
                    "「Optional note」をタップしたときにキーボードがメモ欄と Save ボタンを隠す不具合を修正し、" +
                    "設定 → このアプリ に GitHub リンクを追加しました"
            )
        )),
        Entry("3.52", "2026-12-18", listOf(
            i(
                "查清一个旧遗留：宽屏模拟下点「全部凭证」没反应不是 App 的问题，是模拟宽屏时系统手势区错位吃掉了底部触摸。没有功能改动",
                "Cleared up an old loose end: tapping All vouchers under the simulated wide screen was not " +
                    "an app bug — the system gesture area is misaligned when the display size is overridden " +
                    "and swallows touches near the bottom. No functional change",
                "以前からの宿題をひとつ解決：画面サイズを上書きして広く表示したときに「すべての仕訳」が反応しなかったのは " +
                    "アプリの不具合ではなく、そのときシステムのジェスチャー領域がずれて下端のタッチを吸ってしまうためでした。" +
                    "機能の変更はありません"
            )
        )),
        Entry("3.51", "2026-12-18", listOf(
            i(
                "对话框与小流程（语言、预算、账本、删除确认、更新日志、WebDAV、CSV 导入导出）收进独立的 MainDialogs 类，" +
                    "页面类化到此完成。行为和外观不变",
                "The dialogs and small flows (language, budget, books, delete confirms, changelog, WebDAV, CSV " +
                    "import/export) now live in their own MainDialogs class, completing the page-class split. " +
                    "Behaviour and appearance are unchanged",
                "ダイアログと小さな処理（言語・予算・帳簿・削除確認・変更履歴・WebDAV・CSV の入出力）を独立した " +
                    "MainDialogs クラスにまとめ、ページクラス化が完了しました。動作と見た目は変わりません"
            )
        )),
        Entry("3.50", "2026-12-16", listOf(
            i(
                "记账表单也变成独立的页面类（EditorPage），不再挂在主界面上。行为和外观不变",
                "The entry form is now its own page class (EditorPage) as well instead of being attached to " +
                    "the main screen. Behaviour and appearance are unchanged",
                "記帳フォームも独立したページクラス（EditorPage）になりました。動作と見た目は変わりません"
            )
        )),
        Entry("3.49", "2026-12-16", listOf(
            i(
                "首页也变成独立的页面类（HomePage），不再挂在主界面上。行为和外观不变",
                "The home screen is now its own page class as well instead of being attached to the main " +
                    "screen. Behaviour and appearance are unchanged",
                "ホーム画面も独立したページクラス（HomePage）になりました。動作と見た目は変わりません"
            )
        )),
        Entry("3.48", "2026-12-16", listOf(
            i(
                "右栏面板（编辑面板、二级页面板）的开关逻辑收进独立的 RightPane 类，不再挂在主界面上。行为和外观不变",
                "The right-hand panel logic (editor pane and secondary panes) now lives in its own RightPane " +
                    "class instead of being attached to the main screen. Behaviour and appearance are unchanged",
                "右ペイン（編集ペインと二次ペイン）の開閉ロジックを独立した RightPane クラスにまとめました。" +
                    "動作と見た目は変わりません"
            )
        )),
        Entry("3.47", "2026-12-16", listOf(
            i(
                "三件收尾：界面里的零散尺寸统一成设计 token；旧格式导入外币记录时新建的账户会直接带该币种；" +
                    "批量拉取汇率加了 6 小时缓存和失败重试/退回缓存",
                "Three clean-ups: scattered sizes now use design tokens; accounts newly created while importing " +
                    "old-format foreign-currency rows now carry that currency; fetching exchange rates got a " +
                    "six-hour cache plus retries and a fallback to cached rates",
                "3 つの仕上げ：画面上の散らばった寸法をデザイントークンに統一。旧形式の外貨記録を取り込むときに" +
                    "新しく作られる口座がその通貨を持つように。為替の一括取得に 6 時間のキャッシュと再試行・" +
                    "キャッシュへのフォールバックを追加"
            )
        )),
        Entry("3.46", "2026-12-16", listOf(
            i(
                "修掉设置页点备份（或汇率）进入时两页文字叠在一起的毛病：新页面现在带不透明底色，只做位移，不再一边淡入一边让旧页透出来",
                "Fixed the overlapping text when opening backups (or rates) from settings: the incoming page " +
                    "now has an opaque background and slides in without fading, so the old page no longer " +
                    "shows through during the transition",
                "設定からバックアップ（または為替）を開くときにページの文字が重なる不具合を修正しました。" +
                    "新しいページが不透明な背景を持ち、フェードせずにスライドインするようになったため、" +
                    "切り替え中に前のページが透けて見えなくなりました"
            )
        )),
        Entry("3.45", "2026-12-16", listOf(
            i(
                "设置页也变成独立的页面类（SettingsPage）。行为和外观不变",
                "The settings page is now its own page class as well. Behaviour and appearance are unchanged",
                "設定ページも独立したページクラス（SettingsPage）になりました。動作と見た目は変わりません"
            )
        )),
        Entry("3.44", "2026-12-16", listOf(
            i(
                "统计页变成独立的页面类（StatsPage），不再挂在主界面上。行为和外观不变",
                "The stats page is now its own page class instead of functions attached to the main screen. " +
                    "Behaviour and appearance are unchanged",
                "統計ページを独立したページクラス（StatsPage）にしました。動作と見た目は変わりません"
            )
        )),
        Entry("3.43", "2026-12-15", listOf(
            i(
                "平板上的报表也进右栏：首页点结余卡片，报表贴在右侧，列表留在左边；报表里点全部凭证，" +
                    "凭证也贴在右栏。返回箭头或 Esc 退回上一层。手机和窄窗口仍是整页",
                "Reports now open in the right pane on tablets: tapping the balance tile on the home screen " +
                    "shows reports on the right while the list stays on the left, and tapping all vouchers " +
                    "inside the report docks the voucher list there too. Back or Esc steps back. Phones " +
                    "and narrow windows still use full pages",
                "タブレットではレポートも右ペインに表示されます。ホームの残高タイルをタップすると右にレポート、左に一覧が残り、" +
                    "レポート内の「すべての伝票」で伝票一覧も右ペインに開きます。戻るボタンや Esc で一段戻ります。" +
                    "スマートフォンと狭いウィンドウは従来どおり全画面です"
            )
        )),
        Entry("3.42", "2026-12-15", listOf(
            i(
                "账户与科目页在够宽的时候拆成两列：左边科目，右边账户（带余额），下面的维度和标签仍是整行。" +
                    "右栏面板里放得下就两列，窄了自动回单列；手机上不变",
                "The accounts and categories page now uses two columns when there is room: categories on the " +
                    "left, accounts with their balances on the right, with dimensions and tags below as before. " +
                    "Inside the side panel it splits when it fits and falls back to one column when narrow; " +
                    "phones are unchanged",
                "口座と科目のページは、幅が足りるときに 2 列になります。左に科目、右に口座（残高つき）、" +
                    "下のディメンションとタグは従来どおり全幅です。右ペインでは幅が足りれば 2 列、狭ければ 1 列に戻り、" +
                    "スマートフォンは変わりません"
            )
        )),
        Entry("3.41", "2026-12-14", listOf(
            i(
                "把 4300 多行的主界面拆成七个文件：首页、统计、设置、记账表单、对话框与导入导出各住一个文件，" +
                    "主界面只留下壳、导航和页面切换。行为不变",
                "The 4,300-line main screen is now split across seven files: home, stats, settings, the entry " +
                    "form, and dialogs with import/export each live in their own file, while the activity keeps " +
                    "only the shell, navigation and page switching. No behaviour changes",
                "4300 行を超えていたメイン画面を 7 つのファイルに分割しました。ホーム、統計、設定、記帳フォーム、" +
                    "ダイアログと入出力がそれぞれ別ファイルになり、アクティビティにはシェル・ナビゲーション・" +
                    "画面切り替えだけが残ります。動作は変わりません"
            )
        )),
        Entry("3.40", "2026-12-14", listOf(
            i(
                "平板上的二级页面也进右栏：在设置里点账户、周期、汇率或备份，设置页自动收窄留在左边，" +
                    "第二个页面贴在右栏里，自带返回按钮；窗口变窄时会切成整页，变宽再贴回来。手机上不变",
                "Secondary pages now open in the right pane on tablets: tapping accounts, recurring, rates " +
                    "or backups in Settings narrows Settings on the left and opens the page in a right-hand " +
                    "panel with its own back button. Narrowing the window switches to a full page and widening " +
                    "docks it again. Phones are unchanged",
                "タブレットでは二次ページも右ペインに開くようになりました。設定で口座・定期・為替・バックアップを" +
                    "タップすると、設定は左に縮んで残り、ページは右のペインに独自の戻るボタン付きで開きます。" +
                    "ウィンドウが狭くなると全画面ページに切り替わり、広げると再び右にドッキングします。" +
                    "スマートフォンは変わりません"
            )
        )),
        Entry("3.39", "2026-12-12", listOf(
            i(
                "平板编辑搬进右栏：表单贴着屏幕右边出现，正好占住详情/概况的位置，列表完整留在左边还能滚动；" +
                    "改账户或类型只重画面板；返回或 Esc 回到原来的详情与选中，滚动位置不丢；保存后刷新首页。" +
                    "窗口变窄会自动换成全屏编辑。手机不变",
                "Editing on tablets now lives in the right pane: the form docks to the right edge where the " +
                    "detail pane used to be, while the list stays fully visible and scrollable on the left. " +
                    "Changing the account or type rebuilds only the pane, and returning or pressing Esc brings " +
                    "back the same detail and selection without losing scroll position. Saving refreshes the " +
                    "list. Narrowing the window falls back to the full-screen editor. Phones are unchanged",
                "タブレットの編集を右ペインに移しました。フォームは画面の右端（詳細パネルの位置）に表示され、" +
                    "一覧は左に残ったままスクロールできます。口座や種別を変えても再描画されるのはペインだけ。" +
                    "戻る・Esc で元の詳細と選択に戻り、スクロール位置も失いません。保存後は一覧を更新します。" +
                    "ウィンドウが狭くなると全画面編集に切り替わります。スマートフォンは変わりません"
            )
        )),
        Entry("3.38", "2026-12-12", listOf(
            i(
                "键盘与鼠标：编辑页里数字和运算符直接用键盘输，回车等于键盘上的「=」，Esc 关面板/取消选中/关弹窗；" +
                    "宽屏首页方向键换选中、回车打开编辑；鼠标右键行有编辑/删除菜单。手机上不受影响",
                "Keyboard and mouse: type amounts with the physical keyboard (digits and operators), Enter acts " +
                    "like the keypad's equals, and Esc closes sheets, clears the selection or dismisses dialogs. " +
                    "On wide screens the arrow keys move the selection and Enter opens the editor; right-clicking " +
                    "a row offers edit and delete. Phones are unaffected",
                "キーボードとマウス：編集画面では数字と演算子をキーボードから直接入力でき、Enter はキーパッドの「=」、" +
                    "Esc はシートを閉じる・選択解除・ダイアログを閉じる。広い画面では矢印キーで選択を移動し、" +
                    "Enter で編集を開きます。行の右クリックで編集・削除メニュー。スマートフォンは変わりません"
            )
        )),
        Entry("3.37", "2026-12-12", listOf(
            i(
                "平板上的编辑改成居中弹窗：640dp 宽的卡片浮在列表上，列表在后面变暗但仍可见；" +
                    "改账户/类型只换卡片、不动列表；返回或保存后回到原来的列表和选中，滚动位置不丢。手机不变",
                "Editing on tablets is now a centred modal: a 640dp card floats over the list, which stays " +
                    "visible behind a scrim. Changing the account or type swaps only the card, the list stays " +
                    "put, and returning or saving restores the same list and selection without losing your " +
                    "scroll position. Phones are unchanged",
                "タブレットの編集を中央のモーダルにしました。640dp のカードが一覧の上に浮かび、一覧は暗く" +
                    "なりつつ見えたままです。口座や種別を変えてもカードだけが差し替わり、一覧はそのまま。" +
                    "戻る・保存後は元の一覧と選択に戻り、スクロール位置も失いません。スマートフォンは従来どおりです"
            )
        )),
        Entry("3.36", "2026-12-12", listOf(
            i(
                "平板首页改成「列表 + 详情」：左边是记录列表，右边默认显示本月概况；" +
                    "点一行，右栏就换成这条的详情（金额 / 账户 / 商户 / 备注 / 折扣），" +
                    "带编辑、删除、返回概况。再点同一行或按返回回到概况。手机上点一行仍然直接进编辑",
                "Home is now a list-plus-detail layout on tablets: the record list on the left, this " +
                    "month's summary on the right by default, and tapping a row swaps the right pane to " +
                    "that entry's details (amount, account, merchant, note, discount) with edit, delete " +
                    "and back-to-summary. Tapping the row again or pressing back returns to the summary. " +
                    "On phones a tap still opens the editor directly",
                "タブレットのホームを「一覧 + 詳細」にしました。左が記録一覧、右は既定で今月の概要、" +
                    "行をタップすると右側がその記録の詳細（金額・口座・店舗・メモ・割引）に変わり、" +
                    "編集・削除・概要へ戻るボタンがあります。同じ行をもう一度タップするか戻るキーで概要に戻ります。" +
                    "スマートフォンでは従来どおりタップで編集画面が開きます"
            )
        )),
        Entry("3.35", "2026-12-12", listOf(
            i(
                "大屏不再留白：页面铺满可用宽度（只留 16dp 页边距，表单仍 640dp）。" +
                    "首页两栏随宽度伸缩、月份条收进左栏；统计改成「左图表 / 右明细」；" +
                    "设置在超宽屏排三列",
                "Large screens now use the full width instead of a centred 840dp column: pages run " +
                    "edge to edge (16dp page margin) while forms stay at 640dp. Home's two columns stretch, " +
                    "the month bar moves into the left column, stats becomes charts on the left and the " +
                    "category list on the right, and settings uses three columns on very wide windows",
                "大画面で余白を残さないようにしました。ページは利用可能な幅いっぱい（左右 16dp のみ、" +
                    "フォームは 640dp のまま）に広がります。ホームの 2 列は幅に追従し、月バーは左列へ、" +
                    "統計は左にグラフ・右に内訳、設定は超ワイドで 3 列になります"
            )
        )),
        Entry("3.34", "2026-12-12", listOf(
            i(
                "宽屏首页改成两栏：左边本月概况（支出 / 预算 / 收入结余 / 日历），右边最近记录；" +
                    "月份条横跨两栏。另外修掉导航轨标签被切掉下半截的问题（单项高度 72→80dp）",
                "The home screen now uses two columns on wide screens: this month's summary (expense, " +
                    "budget, income and balance, calendar) on the left and recent entries on the right, with " +
                    "the month bar spanning both. Also fixed the navigation rail clipping the bottom half of " +
                    "its labels (item height 72→80dp)",
                "大画面のホームを 2 列にしました。左が今月の概要（支出・予算・収入と残高・カレンダー）、" +
                    "右が最近の記録で、月バーは 2 列にまたがります。ナビゲーションレールのラベルの下半分が" +
                    "切れる問題も修正しました（項目の高さ 72→80dp）"
            )
        )),
        Entry("3.33", "2026-12-12", listOf(
            i(
                "宽屏内容布局：设置页排两列（语言/币种/汇率/预算 与 管理/WebDAV/关于），" +
                    "报表页的「试算平衡」「会计等式」并排，统计页的环形图与分类明细并排。" +
                    "只在 ≥840dp 出现，窄屏顺序不变",
                "Wide-screen content: settings now uses two columns (language/currency/rate/budget on the " +
                    "left, management/WebDAV/about on the right), the report puts trial balance and the " +
                    "accounting equation side by side, and stats pairs the donut with the category list. " +
                    "Only at 840dp and up; narrow layouts keep their order",
                "大画面の内容レイアウト：設定は 2 列（左：言語・通貨・レート・予算、右：管理・WebDAV・" +
                    "アプリ情報）、レポートは試算表と会計等式を並べ、統計はドーナツとカテゴリ内訳を並べます。" +
                    "840dp 以上のみで、狭い画面の順序は変わりません"
            )
        )),
        Entry("3.32", "2026-12-12", listOf(
            i(
                "宽屏适配：宽度 ≥600dp 时底栏换成左侧导航轨，内容列最多 840dp（记账表单 640dp）居中，" +
                    "面板也不再横贯整屏；手机横屏顶栏收成 64dp。手机竖屏布局一个像素都不变。" +
                    "旋转、分屏、拖动窗口会重算布局，但保留正在记的账",
                "Large-screen support: at 600dp wide and up the bottom bar becomes a navigation rail, " +
                    "content columns cap at 840dp (640dp for the entry form) and centre, and sheets no " +
                    "longer span the whole window; phone landscape collapses the top bar to 64dp. The " +
                    "phone layout is unchanged pixel for pixel. Rotation, split-screen and window " +
                    "resizing recompute the layout but keep the entry you were making",
                "大画面対応：幅 600dp 以上では下部バーを左のナビゲーションレールに置き換え、本文は最大 " +
                    "840dp（記帳フォームは 640dp）で中央寄せ、シートも全幅ではなくなります。スマートフォンの" +
                    "横向きでは上部バーを 64dp に縮めます。縦向きのレイアウトは 1 ピクセルも変わりません。" +
                    "回転・分割画面・ウィンドウ変更時は再計算しますが、入力中の内容は保持します"
            )
        )),
        Entry("3.31", "2026-12-11", listOf(
            i(
                "导出的 Currency 列补齐 9 个币种：以前只认 5 个符号，本位币是 JPY / HKD / SGD / TWD 时，" +
                    "本币行会被写成 CNY——金额对、币种错，回导之后账就串了",
                "The exported Currency column now knows all nine currencies. It used to recognise only five " +
                    "symbols, so a JPY / HKD / SGD / TWD base was written as CNY: the amount was right, the " +
                    "currency was not, and re-importing mixed the books up",
                "書き出しの通貨列が 9 通貨すべてを認識するようになりました。以前は 5 つの記号しか" +
                    "認識せず、基軸通貨が JPY / HKD / SGD / TWD だと CNY として書かれていました。" +
                    "金額は正しいまま通貨だけ違うため、読み込み直すと帳簿が混ざります"
            ),
            i(
                "老格式（第三方 Sprouts）导入开始读 Currency / Currency rate：外币行按行汇率折成本位币，" +
                    "原币金额与汇率留在分录上；缺汇率的行整条跳过，并在导入结果里说明",
                "Old-format (third-party Sprouts) imports now read the Currency and Currency rate columns: " +
                    "foreign rows are converted at the row's rate and keep their original amount and rate on " +
                    "the posting. Rows without a usable rate are skipped and reported in the import result",
                "旧形式（第三者の Sprouts）の取り込みが Currency / Currency rate 列を読むようになりました。" +
                    "外貨の行は行ごとのレートで基軸通貨に換算し、現地通貨の金額とレートを明細に残します。" +
                    "使えるレートがない行はスキップし、取り込み結果に表示します"
            )
        )),
        Entry("3.30", "2026-12-11", listOf(
            i(
                "新增「设置 → 备份与恢复」：列出本机所有快照，点开先预演会加回几条、删除几条、" +
                    "净资产怎么变；恢复是整本替换，动手前自动再把当前状态存一份",
                "New Settings → Backups: every local snapshot is listed, and opening one previews how many " +
                    "entries it would add back, delete and change the net assets. Restoring replaces the " +
                    "whole book, and the current state is snapshotted first",
                "「設定 → バックアップと復元」を追加しました。端末内のスナップショットを一覧し、開くと何件戻るか・" +
                    "何件消えるか・純資産がどう変わるかを事前に表示します。復元は帳簿全体の置き換えで、" +
                    "実行前に現在の状態を自動で保存します"
            ),
            i(
                "本位币可以切换了：先预演要折算多少条、净资产从多少变多少、缺哪些汇率，确认后切换。" +
                    "历史金额一个数都不动，变的是折算目标——整张汇率表按新基准缩放。" +
                    "CSV 也跟着多写一列 Base currency",
                "The base currency can now be switched: preview how many entries are converted, how net " +
                    "assets change and which rates are missing, then confirm. No historical amount changes; " +
                    "the conversion target does, and the whole rate table is rescaled to the new base. " +
                    "Exported CSV gains a Base currency column",
                "基軸通貨を切り替えられるようになりました。換算対象の件数、純資産の変化、不足しているレートを" +
                    "先に表示し、確認後に切り替えます。過去の金額は一切変わりません（変わるのは換算の基準で、" +
                    "為替表全体を新しい基準に合わせて再計算します）。CSV にも Base currency 列を追加しました"
            ),
            i(
                "汇率表开始留历史：每次改动记一条（手工改、批量拉取、迁移都留），对话框里能看最近 5 条、" +
                    "点一条填回输入框；新增批量拉取（ECB 参考价，只覆盖拿得到的币种）。" +
                    "顺手修掉「打开对话框不做修改、直接保存会把 JPY 汇率截短」的精度问题",
                "The rate table now keeps history: every change is recorded (manual edits, bulk fetch and " +
                    "migration), the dialog lists the latest five and fills one back on tap. New bulk fetch " +
                    "pulls ECB reference rates and only overwrites the currencies it gets. Also fixed: " +
                    "opening the dialog and saving without edits used to truncate the JPY rate",
                "為替表に履歴が付きました。変更のたびに 1 件記録し（手入力・一括取得・移行のいずれも）、" +
                    "ダイアログには直近 5 件を表示してタップで入力欄に戻せます。ECB 参考レートの一括取得も" +
                    "追加し、取得できた通貨だけを上書きします。あわせて、開いてそのまま保存すると JPY の" +
                    "レートが切り捨てられる精度の問題を修正しました"
            ),
            i(
                "记账页点金额栏的币种符号，现在解释「这一笔为什么是这个币种」——点名付款账户、" +
                    "说明币种跟着账户走，不再是一句「稍后支持」",
                "Tapping the currency symbol on the entry screen now explains why this entry is in that " +
                    "currency, naming the paying account and the rule that currency follows the account, " +
                    "instead of the old placeholder text",
                "記帳画面の金額欄の通貨記号をタップすると、「この仕訳がなぜその通貨なのか」を説明するように" +
                    "なりました。支払口座を明示し、通貨は口座に従うことを示します。以前の「後で対応」という" +
                    "固定文言はなくなりました"
            )
        )),
        Entry("3.29", "2026-12-07", listOf(
            i(
                "导出的 CSV 现在按行带币种：外币腿写原币金额 + 币种 + 记账那一刻的汇率，" +
                    "末尾追加一列本位币金额。以前只写本位币金额，导出的文件再导回来外币账就变成人民币账了",
                "Exported CSV now carries the currency per row: a foreign leg is written with its original " +
                    "amount, its currency code and the rate used at the time, plus a trailing base-amount " +
                    "column. It used to hold only the base amounts, so re-importing turned foreign entries " +
                    "into base-currency ones",
                "書き出した CSV は行ごとに通貨を持つようになりました。外貨の行は現地通貨の金額・通貨コード・" +
                    "記帳時のレートを書き、末尾に基軸通貨換算額の列を足します。以前は基軸通貨の金額しか" +
                    "書いておらず、読み込み直すと外貨の仕訳が基軸通貨の仕訳になっていました"
            )
        )),
        Entry("3.28", "2026-12-07", listOf(
            i(
                "新增「设置 → 汇率」：9 个币种里除本位币外逐个列出当前汇率和上次填写时间，" +
                    "留空保存即删除这条汇率；设置页那一行右侧显示已登记几个币种",
                "New Settings → Rate page: every currency except the base one is listed with its current rate " +
                    "and when it was last edited, and saving an empty field removes that rate. The settings row " +
                    "shows how many currencies already have a rate",
                "「設定 → 為替レート」を追加しました。基軸通貨を除く通貨ごとに現在のレートと最終入力を表示し、" +
                    "空欄で保存するとそのレートを削除します。設定の行には登録済みの通貨数を表示します"
            ),
            i(
                "二级页面（账户 / 定期 / 凭证 / 汇率）返回时回到进来的那一页，不再一律掉回首页",
                "Secondary pages (accounts, recurring, vouchers, rates) now return to the page you came from " +
                    "instead of always dropping back to home",
                "副次画面（口座・定期・伝票・為替レート）から戻ると、開いた元の画面に戻るようになりました"
            )
        )),
        Entry("3.27", "2026-12-07", listOf(
            i(
                "报表页分开口径：账户余额按账户自己的币种显示，有外币的组会在小计后标明「本位币折算」；" +
                    "新增「按币种」汇总卡，跨币种的余额按币种分别列出",
                "The report page separates the two viewpoints: account balances show each account's own currency, " +
                    "groups containing foreign accounts mark their subtotal as a base-currency equivalent, and a new " +
                    "By currency card lists balances per currency",
                "レポート画面で基準を分けました：口座残高は口座ごとの通貨で表示し、外貨口座を含むグループの小計には" +
                    "「基軸通貨換算」と明記します。通貨別の合計カードも追加し、通貨ごとに残高を並べます"
            )
        )),
        Entry("3.26", "2026-12-07", listOf(
            i(
                "有历史的账户现在也能改币种了：填一次当时的汇率，把历史按它折算过去。" +
                    "会先告诉你影响几条、净资产怎么变，并自动备份一份快照——这是改账，数字会变",
                "Accounts with history can change currency now: enter the rate you used and the history " +
                    "gets converted at it. You are told how many entries are affected and how net assets " +
                    "change, and a snapshot is saved first. This does rewrite the books",
                "履歴のある口座も通貨を変更できるようになりました。当時のレートを一度入力すると、履歴がそれで換算されます。" +
                    "対象件数と純資産の変化を先に表示し、スナップショットも自動保存します（帳簿を書き換える操作です）"
            )
        )),
        Entry("3.25", "2026-12-07", listOf(
            i(
                "外币账户可以按原币记账了：金额按该币种输入，表单里填一次汇率（会记住），" +
                    "下面实时显示折成人民币的参考值；列表显示原币，详情页显示 ≈ 本位币",
                "Foreign accounts can now be booked in their own currency: enter the amount in that currency, " +
                    "fill the rate once (it is remembered), and the form shows the equivalent as you type. " +
                    "Lists show the original amount and the detail shows the ≈ base value",
                "外貨口座を現地通貨で記帳できるようになりました。金額はその通貨で入力し、レートは一度入力すれば記憶されます。" +
                    "入力中は基軸通貨換算の参考値を表示し、一覧は現地通貨、詳細は ≈ 基軸通貨を表示します"
            )
        )),
        Entry("3.24", "2026-12-07", listOf(
            i(
                "账户可以设币种了（9 个币种，JPY / KRW 不带小数）。已经有记账的账户暂不允许改币种——" +
                    "历史金额是按旧币种记的；把历史按汇率重标会作为单独的操作在后续提供。记账侧还没变",
                "Accounts can now carry a currency (nine of them; JPY and KRW have no decimals). " +
                    "An account that already has entries cannot change currency yet, because its history was " +
                    "booked in the old one; relabelling it at a rate will come separately. Booking is unchanged",
                "口座に通貨を設定できるようになりました（9 通貨、JPY と KRW は小数なし）。" +
                    "すでに仕訳がある口座は通貨を変更できません（履歴は旧通貨で記録されているため）。" +
                    "履歴を為替で付け替える操作は別途提供します。記帳側はまだ変わりません"
            )
        )),
        Entry("3.23", "2026-12-07", listOf(
            i(
                "多币种的第一步（数据地基），界面和数字都不变：账户可以带币种，" +
                    "每张凭证记住记账时的本位币，每条分录同时存原币与本位币金额",
                "First step towards multiple currencies, with no visible change: accounts can carry a " +
                    "currency, each entry remembers the base currency it was booked in, and every posting " +
                    "stores both the original and the base amount",
                "多通貨対応の第一歩（データ基盤）。画面も数字も変わりません：口座に通貨を持てるようになり、" +
                    "各仕訳は記帳時の基軸通貨を覚え、各明細は現地通貨と基軸通貨の両方の金額を保持します"
            )
        )),
        Entry("3.22", "2026-12-07", listOf(
            i(
                "日历表头显示本周净额——它和收起时看到的那一行是同一周。切到别的月份、" +
                    "或选中别的周的日子时不显示（那时挂「本周」是错的）",
                "The calendar header now shows this week's net, matching the row you see when collapsed. " +
                    "It stays hidden in other months, or when the selected day belongs to another week",
                "カレンダー見出しに今週の収支を表示します。たたんだ時に見えている行と同じ週です。" +
                    "別の月や、別の週の日を選んでいるときは表示しません"
            )
        )),
        Entry("3.21", "2026-12-07", listOf(
            i(
                "日历表头不再重复显示当月净额——那正是上面 Balance 的数字。表头只剩标题与折展箭头，" +
                    "日历只负责「哪天花了多少」",
                "The calendar header no longer repeats the month net: that is exactly the Balance figure " +
                    "above. The header keeps just the title and the expand arrow, and the calendar only " +
                    "answers how much was spent on which day",
                "カレンダー見出しの当月収支は削除しました。上の Balance と同じ数字だからです。" +
                    "見出しはタイトルと開閉矢印だけになり、カレンダーは「どの日にいくら使ったか」に専念します"
            )
        )),
        Entry("3.20", "2026-12-07", listOf(
            i(
                "日历的周末表头（Sun / Sat）单独着色，和工作日分开；日期格的颜色仍然只表达" +
                    "今天、选中、有记录、空这四种状态",
                "Weekend labels (Sun / Sat) in the calendar header now use their own colour, separate " +
                    "from weekdays; the day cells keep expressing only today, selected, has entries and empty",
                "カレンダーの週末見出し（Sun / Sat）を平日と別の色にしました。日付マスの色は" +
                    "今日・選択中・記録あり・空の 4 状態の表現のままです"
            )
        )),
        Entry("3.19", "2026-12-06", listOf(
            i(
                "默认账本名跟随界面语言：以前账本名按首次启动时的语言写死，切语言后还是中文；" +
                    "现在没改过名就显示当前语言的默认名，改过名则保留你起的名字",
                "The default book name now follows the interface language: it used to be frozen in " +
                    "whatever language ran on first launch. If you have not renamed it, it shows the " +
                    "localised default; a name you set is kept as is",
                "既定の帳簿名が画面の言語に追従するようになりました。以前は初回起動時の言語で固定され、" +
                    "言語を変えても中国語のままでした。名前を変更していなければ現在の言語の既定名を、" +
                    "変更していればその名前を表示します"
            )
        )),
        Entry("3.18", "2026-12-06", listOf(
            i(
                "拉丁语彩蛋补齐：应用名改为 Codex nummorum，月份改用属格（Decembris），" +
                    "日期分组写 3 Decembris, Iov，日期选择器的星期首字母与趋势图的月份缩写也跟着换",
                "The Latin easter egg is complete: the app name is now Codex nummorum, months use the " +
                    "genitive (Decembris), day headers read 3 Decembris, Iov, and the date picker's " +
                    "weekday initials and the trend chart's month abbreviations follow",
                "ラテン語の隠し要素を補完：アプリ名を Codex nummorum に、月名は属格（Decembris）に、" +
                    "日付の見出しは 3 Decembris, Iov、日付選択の曜日頭文字と推移グラフの月略称も合わせました"
            )
        )),
        Entry("3.17", "2026-12-06", listOf(
            i(
                "设置页整理：卡片标题统一成同一个字号与颜色，标题、正文、行图标对齐到同一条左沿，" +
                    "行间分隔线正好从文字列开始；About 的版本号从卡片底部移到标题右侧",
                "Settings tidy-up: card titles share one size and colour, titles, body text and row icons " +
                    "line up on a single left edge, and row dividers start exactly at the text column. " +
                    "The version in About moved from the bottom of the card up beside the title",
                "設定画面の整理：カード見出しの文字サイズと色を統一し、見出し・本文・行アイコンを同じ左端に揃え、" +
                    "行間の区切り線は文字列の位置から引くようにしました。About のバージョン表記は" +
                    "カード下端から見出しの右へ移動しています"
            )
        )),
        Entry("3.16", "2026-12-06", listOf(
            i(
                "列表里直接用气泡标出退款与折扣（带金额），不用打开编辑器才知道这笔有没有优惠",
                "Refunds and discounts now show up as bubbles in the list, with the amount, " +
                    "so you no longer have to open an entry to see whether it had one",
                "一覧に返金・割引をバブル（金額つき）で表示するようになりました。" +
                    "編集画面を開かなくても、その仕訳に適用があったか分かります"
            ),
            i(
                "修复：WebDAV 设置对话框把最后一个输入框切掉了一半（量高度时用错了宽度），" +
                    "现在内容装得下就不再出现滚动条",
                "Fixed: the WebDAV settings dialog cut off the last input field (it measured the " +
                    "content at the wrong width). When the content fits, there is no scrollbar now",
                "修正：WebDAV 設定ダイアログで最後の入力欄が途中で切れていました（高さを測る幅が誤り）。" +
                    "内容が収まる場合はスクロールバーが出なくなりました"
            ),
            i(
                "About 里的版本号与上面的说明文字重新左对齐",
                "The version line in About is aligned with the description text above it again",
                "About 内のバージョン表記を、上の説明文と左揃えに戻しました"
            )
        )),
        Entry("3.15", "2026-12-06", listOf(
            i(
                "首页日历默认收起成一行（今天所在的那一周），点表头展开成整月。" +
                    "选了某天会跟着那一天走；表头右侧直接给出当月净额",
                "The home calendar now starts collapsed to a single row (the week you are in); " +
                    "tap the header to open the whole month. It follows the day you pick, and the " +
                    "month net sits right in the header",
                "ホームのカレンダーは 1 行（今日の週）にたたんだ状態で始まり、見出しをタップすると 1 か月分に展開します。" +
                    "選んだ日に追従し、見出しの右側に当月の収支を表示します"
            ),
            i(
                "首页密度重排：月份条与筛选入口并成一行（月份居中）、支出卡内边距收窄且预算入口改成" +
                    "金额右侧的按钮、大标题降到 120dp 并在滚动 40dp 内收起。一屏能多看到 3–4 条记录",
                "Denser home page: the month bar and filter entry share one row with the month centred, " +
                    "the expenses card got tighter padding with the budget action moved beside the amount, " +
                    "and the large title drops to 120dp, collapsing within 40dp of scroll. " +
                    "Three to four more records fit on screen",
                "ホーム画面を高密度化：月バーと絞り込み入口を 1 行に統合（月名は中央）、支出カードの余白を詰めて" +
                    "予算の入口を金額の右へ移動、大見出しは 120dp にして 40dp スクロールで収納。1 画面に 3〜4 件多く表示できます"
            )
        )),
        Entry("3.14", "2026-12-06", listOf(
            i(
                "首页可以直接点着筛：点日历的某一天 = 只看那天，点「本月支出」= 只看支出，" +
                    "点「收入」= 只看收入，再点一次取消；筛选条件都挂在上面那排 chip 上",
                "You can now filter straight from the home page: tap a day in the calendar for just that day, " +
                    "tap the expenses card for expenses only, tap income for income only, and tap again to clear. " +
                    "Every filter shows up as a chip at the top",
                "ホーム画面からそのまま絞り込めます：カレンダーの日付をタップでその日だけ、" +
                    "「今月の支出」で支出のみ、「収入」で収入のみ、もう一度タップで解除。" +
                    "条件は上のチップに並びます"
            ),
            i(
                "点「结余」跳到报表页（净资产 / 试算平衡 / 账户余额）。" +
                    "顶部三个数字只跟维度与「某一天」走，方向筛选只作用于下面的列表",
                "Tapping balance opens the report page with net assets, trial balance and account balances. " +
                    "The three headline figures only follow dimensions and a chosen day, " +
                    "while the expense/income filter applies to the list below",
                "「収支」をタップするとレポート画面（純資産・試算表・口座残高）へ移動します。" +
                    "上部の 3 つの数字は軸と「特定の日」にのみ追従し、支出・収入の絞り込みは下の一覧にだけ効きます"
            )
        )),
        Entry("3.13", "2026-12-06", listOf(
            i(
                "首页加了只读月历：每格是日号和当天收支净额，一周从周日开始，今天用主色加粗标出。" +
                    "跟上面的数字同口径，跟随月份切换与维度筛选；只显示，不响应点击",
                "The home page gained a read-only month calendar: each cell shows the day and that day's net, " +
                    "weeks start on Sunday, and today is marked in the accent colour. It follows the same " +
                    "figures as the rest of the page and respects the month and filters. It only displays",
                "ホーム画面に読み取り専用の月カレンダーを追加：各マスに日付とその日の収支差額を表示し、" +
                    "週は日曜始まり、今日はアクセント色の太字で示します。上の数字と同じ基準で、" +
                    "月の切り替えと絞り込みに追従します。表示のみでタップには反応しません"
            )
        )),
        Entry("3.12", "2026-12-06", listOf(
            i(
                "记账表单补上时刻：日期下面一行，点开是时/分两列滚轮，打开时落在当前时刻。" +
                    "时刻是可选的，默认不记，已有值可以一键清除",
                "The entry form now takes a time: a row under the date opens hour and minute wheels, " +
                    "starting at the current time. The time is optional, off by default, and can be " +
                    "cleared in one tap when it is set",
                "記帳フォームに時刻を追加：日付の下の行を開くと時・分のホイールが出て、現在時刻から選べます。" +
                    "時刻は任意で既定は「記録しない」、設定済みなら 1 タップで解除できます"
            ),
            i(
                "转账也能记时刻，填好的分钟会随导出的凭证 CSV 一起写出、也能导回来",
                "Transfers can carry a time too, and the minute you set is written to the exported " +
                    "voucher CSV and read back on import",
                "振替にも時刻を記録でき、設定した分は書き出す仕訳 CSV に含まれ、取り込み時にも戻ります"
            )
        )),
        Entry("3.11", "2026-12-06", listOf(
            i(
                "长按右下角的 + 打开「更多」：转账、往来（借入 / 借出）、报销、期初余额收进一个面板，" +
                    "每一行直接显示待还 / 待收。没有新增交易类型，底栏仍是四项",
                "Long-press the plus button for a More sheet: transfers, loans (borrowed or lent), " +
                    "reimbursements and opening balances in one place, each row showing what is still owed. " +
                    "No new transaction types, and the bottom bar stays at four tabs",
                "右下の + を長押しすると「その他」パネルが開きます：振替、貸借（借入・貸出）、立替精算、開始残高を" +
                    "一つにまとめ、各行に未返済・未回収の状態を表示します。取引の種類は増えず、下部バーは 4 つのままです"
            ),
            i(
                "导出补上 Date time 的分钟：凭证带时刻就写真实时间，回读再挂回去；" +
                    "旧的 00:00 明确当作占位符，不会变成午夜记账，也不会覆盖库里已有的时刻",
                "Exports now carry the minute in the Date time column: entries with a time write it out " +
                    "and read it back. The old 00:00 is treated as a placeholder, so it neither becomes " +
                    "a midnight entry nor overwrites the minute already stored",
                "書き出しの Date time に分まで入るようになりました：時刻を持つ仕訳は実際の時刻を書き出し、" +
                    "読み込み時に戻します。従来の 00:00 はプレースホルダーとして扱い、深夜の記録にも既存の時刻の上書きにもなりません"
            ),
            i(
                "语言菜单多了一项 Latina（拉丁语）彩蛋：界面文案、账户与科目、月份与星期全部翻译。" +
                    "顺带修掉英文界面露出 11 个 i18n key、日语界面星期显示成中文",
                "The language menu gained a Latin easter egg: interface text, accounts, months and weekdays " +
                    "are all translated. Also fixes eleven i18n keys leaking into the English UI and Chinese " +
                    "weekday names showing up in Japanese",
                "言語メニューに Latina（ラテン語）の隠し要素を追加：画面の文言、口座と科目、月と曜日まで翻訳しました。" +
                    "あわせて、英語画面に 11 個の i18n キーが露出する問題と、日本語画面で曜日が中国語になる問題を修正しました"
            )
        )),
        Entry("3.10", "2026-12-06", listOf(
            i(
                "导出按 Sprouts 的约定写：转账写 Payment account 到 Account receivable、" +
                    "折扣单独一行 Type=Transfer 且 Category=Discount、退款仍是正数的 Expense。" +
                    "导出文件现在能被 Sprouts 直接读回",
                "Exports follow the Sprouts conventions: transfers use Payment account to Account receivable, " +
                    "discounts get their own Transfer row with Category Discount, and refunds stay a positive Expense. " +
                    "Exported files can now be read back by Sprouts",
                "書き出しを Sprouts の作法に合わせました：振替は Payment account から Account receivable、" +
                    "割引は Category が Discount の Transfer 行を追加、返金は正の Expense のまま。" +
                    "書き出したファイルを Sprouts でそのまま読み込めます"
            ),
            i(
                "修复：含多行备注的凭证导出后再导入会被拆碎，行数与列位都对不上",
                "Fixed: entries with multi-line notes were shredded on export and re-import, " +
                    "misaligning both row counts and columns",
                "修正：複数行のメモがある仕訳は、書き出して再取り込みすると分割され、行数も列もずれていました"
            ),
            i(
                "修复：同名科目回读时串类——库里的两个「其他」（支出与收入）现在按凭证类型区分",
                "Fixed: same-named subjects were confused on import. " +
                    "The two accounts called Other, one expense and one income, are now told apart by entry type",
                "修正：同名の科目が取り込み時に混同されていました。" +
                    "支出用と収入用の 2 つの「その他」を、仕訳の種類で区別します"
            )
        )),
        Entry("3.9", "2026-12-06", listOf(
            i(
                "金额输入面板改成 M3 bottom sheet：顶部拖拽条、28dp 圆角、右对齐的取消与保存；" +
                    "折扣与退款备注在同一面板填写。返回键先收面板，不再出现「页面已退出、面板仍浮着」",
                "The amount panel is now an M3 bottom sheet: drag handle, 28dp top corners, cancel and save aligned right. " +
                    "Discount and refund notes are entered in the same panel. Back dismisses the panel first, so it no longer outlives the page",
                "金額入力パネルを M3 のボトムシートに変更：上部のドラッグハンドル、28dp の角丸、右寄せのキャンセルと保存。" +
                    "割引と返金のメモも同じパネルで入力します。戻るキーはパネルを先に閉じるため、画面を閉じてもパネルが残りません"
            ),
            i(
                "筛选支持多个维度同时生效：项目、商户、标签四段折叠，可搜索、可多选，语义为同时命中",
                "Filtering now combines dimensions: projects, merchants and tags fold into four searchable sections with multi-select, " +
                    "and every selection must match",
                "複数の軸を同時に絞り込めます：プロジェクト・店舗・タグは折りたたみ式で、検索と複数選択に対応し、" +
                    "すべてに一致するものだけを表示します"
            ),
            i(
                "Sprouts 导入补齐退款与转账：正数 Expense 识别为退款并挂回原支出，" +
                    "Payment account 到 Account receivable 识别为转账；导入结果逐行列出条数",
                "Sprouts import handles refunds and transfers: a positive Expense becomes a refund linked to the original, " +
                    "Payment account to Account receivable becomes a transfer, and the result lists every count",
                "Sprouts の取り込みで返金と振替に対応：正の Expense は返金として元の支出に紐づけ、" +
                    "Payment account から Account receivable は振替として扱います。取り込み結果は件数を項目ごとに表示します"
            ),
            i(
                "银行卡拆成独立账户：ICBC、CCB、各币种 Visa 各自一个资产账户并保留原名，导入时自动创建",
                "Bank cards become separate accounts: ICBC, CCB and each currency Visa get their own asset account " +
                    "under their original names, created on import",
                "銀行カードを個別の口座に分割：ICBC、CCB、通貨ごとの Visa はそれぞれ別の資産口座となり、" +
                    "元の名前を保ちます。取り込み時に自動作成します"
            ),
            i(
                "报表页的账户余额按层级显示：组头给小计、明细缩进；试算平衡状态改成 M3 胶囊",
                "Account balances on the report page are grouped: headers show subtotals and details are indented; " +
                    "the trial-balance state is an M3 tonal chip",
                "レポートの口座残高を階層表示：グループ見出しに小計、明細は字下げ。試算表の状態は M3 のトーナルチップで表示します"
            ),
            i(
                "修复：删除记录时红字冲销按原件日期记账，该月合计归零；此前按当天记账，被删月份照算、当月金额无故减少",
                "Fixed: red-ink reversals post on the original date, so the month nets to zero. " +
                    "They used to post on the current date, leaving the original month counted and shrinking the current one",
                "修正：削除時の赤伝は元の日付で記帳し、その月の合計がゼロに戻ります。" +
                    "以前は当日付で記帳していたため、元の月は残ったまま当月の金額が減っていました"
            ),
            i(
                "修复：新建账本与全新安装的首次启动会闪退；提现手续费科目无法创建。两处都是数据库初始化缺陷",
                "Fixed: a new book or a fresh install crashed on first launch, and the withdrawal fee subject could not be created. " +
                    "Both were database initialization defects",
                "修正：新しい帳簿や新規インストールの初回起動でクラッシュし、引き出し手数料の科目も作成できませんでした。" +
                    "いずれもデータベース初期化の不具合です"
            ),
            i(
                "修复：周期规则的金额面板被表单盖住，「保存」无法点击，规则无法创建",
                "Fixed: the amount panel in recurring rules was covered by the form, so Save could not be tapped " +
                    "and rules could not be created",
                "修正：定期記帳の金額パネルがフォームに隠れて「保存」を押せず、ルールを作成できませんでした"
            )
        )),
        Entry("3.8", "2026-11-29", listOf(
            i(
                "界面按 Material 3 系统性重做：建立间距/尺寸/层级的设计 token（4dp 网格 + 组件规范尺寸），" +
                    "把散落在各页的 528 处硬编码尺寸逐步换成可推导的 token",
                "A systematic Material 3 pass: spacing/size/elevation design tokens (4dp grid plus spec component sizes) " +
                    "replace hardcoded dimensions across the app",
                "Material 3 に沿って全面的に作り直し：間隔・サイズ・階層のデザイントークンを導入し、" +
                    "各画面に散らばっていたハードコード値を置き換えました"
            ),
            i(
                "组件按规范重做：底栏 80dp + 64×32 指示器、筛选 chip 带勾选图标、分段按钮带勾选、" +
                    "列表项 56/72dp、对话框标题 24sp / 列表项 48dp、图标按钮 40dp",
                "Components rebuilt to spec: 80dp navigation bar with a 64×32 indicator, filter chips with a check icon, " +
                    "segmented buttons with a check, 56/72dp list items, 24sp dialog titles with 48dp menu items, 40dp icon buttons",
                "コンポーネントを仕様どおりに再構築：80dp のナビゲーションバーと 64×32 インジケータ、" +
                    "チェック付きフィルタチップ、チェック付きセグメントボタン、56/72dp のリスト項目、" +
                    "24sp のダイアログタイトルと 48dp のメニュー項目、40dp のアイコンボタン"
            ),
            i(
                "动效体系化：容器变换、页面切换、状态变化三类过渡各自固定时长与曲线，为统一入口；" +
                    "按下反馈与页面过渡不再各写一套参数",
                "Motion is now systematic: container transforms, page transitions and state changes each have fixed durations " +
                    "and curves from one place; press feedback and page transitions share parameters",
                "モーションを体系化：コンテナ変換・画面遷移・状態変化のそれぞれに時間と曲線を固定し、" +
                    "押下フィードバックと画面遷移でパラメータを共有します"
            ),
            i(
                "页面模板统一：区块标题降为 titleSmall、列表子标题同档，四页的间距节奏（16 / 12 / 24）一致",
                "Page templates unified: section headers use titleSmall, list subheaders match, and the four tabs share " +
                    "the same spacing rhythm (16 / 12 / 24)",
                "ページテンプレートを統一：セクション見出しは titleSmall、リスト小見出しも同格、" +
                    "4 タブの余白リズム（16 / 12 / 24）を揃えました"
            )
        )),
        Entry("3.7", "2026-11-29", listOf(
            i(
                "Sprouts 导入补齐：账户按名称映射（现金/微信/支付宝/银行卡）、商户与项目按名字建维度、标签自动挂到凭证、日期精确到分钟、" +
                    "多行备注完整保留",
                "Sprouts import is now complete: accounts map by name (cash/WeChat/Alipay/bank card), merchants and projects become dimensions, " +
                    "tags attach to vouchers, times keep their minutes, and multi-line notes are preserved",
                "Sprouts の取り込みを補完：口座は名前で対応づけ（現金/WeChat/Alipay/銀行）、店舗とプロジェクトは軸として作成、" +
                    "タグは仕訳に付与、時刻は分まで保持、複数行のメモもそのまま保持します"
            ),
            i(
                "Sprouts 把「折扣」导出成 Transfer/Discount 行，现在按折扣口径挂到对应支出上（只记录、不进分录）",
                "Sprouts exports discounts as Transfer/Discount rows; they are now attached to the matching expense as a discount (recorded, never posted)",
                "Sprouts は「割引」を Transfer/Discount 行として出力します。対応する支出に割引として紐づけます（記録のみ、仕訳には入りません）"
            ),
            i(
                "CSV 导入前先给预览：新增/更新/未变的条数一次看清，确认后才写入",
                "CSV imports now show a preview first: new, updated and unchanged counts up front, written only after you confirm",
                "CSV 取り込み前にプレビューを表示：追加・更新・変更なしの件数を確認してから書き込みます"
            ),
            i(
                "统计页支持按月/按周/按年切换，趋势图跟随口径；周口径按 ISO 周一开始",
                "The stats page switches between month, week and year, and the trend chart follows; weeks start on Monday",
                "統計ページは月/週/年を切り替えでき、トレンドグラフも連動します。週は月曜始まりです"
            ),
            i(
                "内置 2026 年法定节假日与调休，周期记账的「按工作日」会跳过假期",
                "Legal holidays and makeup workdays for 2026 are built in, so workday rules skip them",
                "2026 年の祝日と振替出勤を内蔵し、「平日」の定期記帳は祝日を飛ばします"
            ),
            i(
                "首页下滑时收起右下角的「+」，上滑或回到顶部再出现，不再挡住列表",
                "The + button tucks away when you scroll down and returns on scroll up, so it no longer covers the list",
                "下にスクロールすると右下の「+」が隠れ、上に戻すと再表示されます"
            ),
            i(
                "维度筛选更顺手：点右侧的 ✕ 直接清除筛选，长列表弹窗可以滚动",
                "Dimension filtering is easier: tap the ✕ to clear it, and long picker lists scroll",
                "軸の絞り込みが使いやすくなりました：右側の ✕ で解除、長い一覧はスクロールできます"
            ),
            i(
                "折扣支持可选备注（如「满 100 减 10」），折扣行显示「¥3.00 · 满 100 减 10」",
                "Discounts take an optional note such as 10 off over 100, shown as ¥3.00 · 10 off over 100",
                "割引に任意のメモを付けられます（例：100 以上で 10 円引き）"
            ),
            i(
                "编辑页的进入/返回动画重写：以右下角按钮为中心缩放，落点精确对齐；底栏点击当前页不再重载，也不再有多余的落回动画",
                "The editor transition is rewritten: it scales around the + button and lands exactly on it. Tapping the current tab no longer " +
                    "reloads the page or plays a stray drop-back animation",
                "編集画面の出入りアニメーションを刷新：右下のボタンを中心に拡大縮小し、位置が正確に一致します。" +
                    "現在のタブを押しても再読み込みせず、余計なアニメーションもありません"
            )
        )),
        Entry("3.6", "2026-11-28", listOf(
            i(
                "周期记账新增「每两周」与「按工作日」：前者 +14 天、后者周一到周五，落在周末都会顺延到周一",
                "Recurring rules gain Every 2 weeks and Weekdays: the former adds 14 days, the latter runs Monday to Friday, both shifting weekends to Monday",
                "定期記帳に「隔週」と「平日」を追加。隔週は 14 日ごと、平日は月〜金で、週末に当たる場合は月曜にずらします"
            ),
            i(
                "首页的维度/标签筛选贯通统计页与报表的凭证流水；净资产、试算平衡仍是全账口径并标注说明",
                "The home dimension/tag filter now also drives the stats page and the report voucher stream; net assets and trial balance stay ledger-wide with a note",
                "ホームの軸/タグ絞り込みが統計ページとレポートの仕訳一覧にも効きます。純資産と試算表は帳簿全体のままで、その旨を表示します"
            ),
            i(
                "WebDAV 同步冲突提示：两边都改过同一条记录时说明共几条、保留远端几条、保留本机几条",
                "WebDAV sync now reports conflicts: when the same entry changed on both sides it says how many were kept from the server and how many locally",
                "WebDAV 同期で競合を通知：同じ記録が両側で変更された場合、合計件数とサーバー側・端末側の採用件数を表示します"
            ),
            i(
                "日语：同捆 Noto Sans JP，汉字改用日文字形；更新日志 3.5 / 3.4 补上日文",
                "Japanese: bundles Noto Sans JP so kanji use Japanese glyphs; the 3.5 and 3.4 changelog entries are now in Japanese too",
                "日本語：Noto Sans JP を同梱し漢字を日本語字形に。更新履歴 3.5 / 3.4 も日本語化しました"
            ),
            i(
                "期初余额与周期规则的金额也改用底部面板式内置键盘；所有金额输入至此统一",
                "Opening balances and recurring rule amounts now use the bottom-sheet keypad too, so every amount input is unified",
                "開始残高と定期ルールの金額も下部パネルの内蔵キーパッドに統一しました"
            ),
            i(
                "设置页的 WebDAV 地址加了说明：填到文件而非目录，填目录会得到 409",
                "The WebDAV URL dialog now explains that it wants the bundle file, not the collection — a directory URL returns 409",
                "WebDAV の URL 欄に説明を追加：コレクションではなくファイルを指定します（ディレクトリだと 409）"
            )
        )),
        Entry("3.5", "2026-11-28", listOf(
            i(
                "记账页的类型扩成 支出 / 转账 / 收入：选转账后隐藏分类，账户卡变成「从账户 / 到账户」，直接生成两腿的转账凭证",
                "Entry types are now Expense / Transfer / Income. Transfer hides the category card and shows From / To accounts, posting a two-leg voucher",
                "記録の種類を 支出 / 振替 / 収入 に拡張。振替を選ぶと分類が隠れ、口座カードが「出金元 / 入金先」に変わり、2 本足の仕訳を作成します"
            ),
            i(
                "微信/支付宝 到 银行卡 的转账可记手续费：默认 0.1%（微信最低 ¥0.01、支付宝最低 ¥0.10），记成独立支出凭证并挂回转账，列表里只做标注",
                "Withdrawals from WeChat/Alipay to a bank card record a fee: 0.1% (min ¥0.01 / ¥0.10), posted as its own voucher linked to the transfer and shown only as an annotation",
                "WeChat/Alipay から銀行カードへの出金では手数料を記録できます。既定 0.1%（最低 ¥0.01 / ¥0.10）。独立した支出仕訳として振替に紐付け、一覧では注記のみ"
            ),
            i(
                "账户新增「支付渠道」（普通账户 / 微信 / 支付宝 / 银行卡），手续费按属性判定，不再看账户名",
                "Accounts gain a Channel attribute (plain / WeChat / Alipay / bank card); the fee rule reads it instead of matching account names",
                "口座に「決済チャネル」（通常 / WeChat / Alipay / 銀行カード）を追加。手数料は口座名ではなく属性で判定します"
            ),
            i(
                "凭证流水支持长按删除（红字冲销），转账也能删，并连带清掉它的手续费与退款凭证",
                "The voucher stream supports long-press delete (red-letter reversal); transfers can be removed together with their fee and refund vouchers",
                "仕訳一覧の長押しで削除（赤伝）に対応。振替も削除でき、手数料・返金の仕訳も同時に片付けます"
            ),
            i(
                "折扣：只记录原价、不参与分录，金额栏左侧显示实付、后面跟小字「原价：¥x」",
                "Discount: recorded only, never posted; the amount card shows the paid amount on the left with a small Original price note after it",
                "割引：元価格の記録用で仕訳には入りません。金額欄は左に実払額、その右に小さく「元価格：¥x」"
            ),
            i(
                "退款：生成独立镜像凭证并指回原记录，列表里只在原记录标注「已退款 ¥x」，可再记或删除",
                "Refund: posts a mirrored voucher linked to the original record, annotated as Refunded ¥x on it, with add and delete from the same row",
                "返金：鏡像の仕訳を作り元の記録に紐付けます。一覧では元の記録に「返金済み ¥x」と注記し、追加・削除もそこから"
            ),
            i(
                "金额输入统一走内置键盘：新增底部面板（像系统 IME 一样撑起半屏），折扣、退款、单科目预算都用它",
                "All amount inputs use the built-in keypad: a new bottom panel that rises like a system IME, used by discount, refund and per-subject budget",
                "金額入力はすべて内蔵キーパッドに統一。システム IME のように下半分を占めるパネルを新設し、割引・返金・科目別予算で使用"
            ),
            i(
                "金额按语言格式化：符号位置、千分位与小数点跟随 locale，始终 2 位小数；存储与算式仍是纯 ASCII",
                "Amounts follow the locale (symbol position, grouping, decimal mark) with 2 fixed decimals; storage and expressions stay ASCII",
                "金額は言語に合わせて整形（記号の位置・桁区切り・小数点）。小数は常に 2 桁。保存と計算式は ASCII のまま"
            ),
            i(
                "第三种界面语言：日本語（仕訳 / 赤伝 / 開始残高 / 試算表 / 純資産），语言设置支持跟随系统",
                "A third UI language: Japanese, with the language setting able to follow the system",
                "3 つ目の表示言語として日本語を追加。言語設定は「システムに従う」にも対応"
            ),
            i(
                "科目名改为显示时翻译：种子科目跟随语言，改过名的按用户文本显示",
                "Subject names are translated at render time: seeded subjects follow the language, renamed ones keep the user's text",
                "科目名は表示時に翻訳。初期科目は言語に追従し、改名したものは入力した名前を表示"
            ),
            i(
                "首页去掉常驻的「维度 · 全部」，筛选收进月份行右侧的图标，生效后才显示 chip",
                "The permanent dimension chip is gone from home; filtering moved to an icon next to the month row and only shows a chip when active",
                "ホームの常設「軸 · すべて」を廃止。絞り込みは月行の右のアイコンに移し、適用時のみチップを表示"
            ),
            i(
                "修复：折扣没有落库；金额面板按键看似无响应；冲销前缀与手续费科目名硬编码中文",
                "Fixed: discount was never persisted; amount panel keys looked unresponsive; reversal prefix and fee subject name were hardcoded in Chinese",
                "修正：割引が保存されていなかった／金額パネルのキーが反応しないように見えた／取消の接頭辞と手数料科目名が中国語固定だった"
            )
        )),        Entry("3.4", "2026-11-28", listOf(
            i(
                "记账页有了内置键盘：不再弹系统输入法，金额输入的是一条算式，保存时求值、落库的是结果",
                "The entry page gets a built-in keypad: no system keyboard, the amount is an expression that is evaluated once on save",
                "金額入力でシステム IME を出さず、記帳ページ下部に固定の自前キーパッドを表示。入力は「計算式」で、保存時に一度だけ評価して結果を保存"
            ),
            i(
                "算式支持加减乘除与括号，顶栏右侧实时显示「= 金额」，按 = 直接把算式折成结果",
                "The expression supports the four operators and parentheses, with a live result on the right; = collapses it",
                "式は四則演算と括弧に対応。上部右側に「= 金額」をリアルタイム表示し、= で式を結果に確定"
            ),
            i(
                "算式里显示 × ÷ −，非法输入（括号不配对、除零等）判为金额无效，不会当成 0",
                "× ÷ − are used in the expression, and malformed input is rejected instead of silently becoming zero",
                "式には × ÷ − を表示。不正な入力（括弧の不一致・ゼロ除算など）は金額無効として扱い、0 にはしない"
            ),
            i(
                "标签管理：账户与科目页可新增、重命名、删除标签，并显示每个标签挂了多少张凭证",
                "Tag management: create, rename and delete tags on the accounts page, with per-tag voucher counts",
                "タグ管理：口座と科目のページで追加・改名・削除ができ、各タグに何件の仕訳が付いているか表示"
            ),
            i(
                "CSV 带上项目、商户与标签，回导时一并还原（缺少标签的行不会清空已有标签）",
                "CSV now carries project, merchant and tags, restored on import without clearing tags when absent",
                "CSV にプロジェクト・店舗・タグを含め、読み込み時に復元（タグの無い行は既存タグを消しません）"
            ),
            i(
                "设备侧 build.sh 修好 aapt2 的资源编译（字体一直没进资源表），手机可以独立出包",
                "The device-side build script now compiles all resources, so the phone can build the APK on its own",
                "端末側 build.sh の aapt2 リソースコンパイルを修正（フォントがリソース表に入っていなかった）。スマホ単体で APK を出せます"
            )
        )),
        Entry("3.3", "2026-11-28", listOf(
            i(
                "凭证级标签：记账时可打多个标签，首页显示 #标签，维度筛选里可按标签筛",
                "Voucher-level tags: add several tags per voucher, shown as #tag on the home page and usable as a filter"
            ),
            i(
                "凭证流水页：转账、期初余额、周期补记的凭证以前看不到，现在按日期全部列出",
                "A voucher stream page: transfers, opening balances and recurring postings are now listed by date"
            ),
            i(
                "周期支持每周与每年，规则还可以编辑（排期没变时保留原有进度）",
                "Recurring rules support weekly and yearly repeats, and can be edited without resetting their progress"
            ),
            i(
                "预算可沿用上月：只补本月还没设的科目",
                "Budgets can be copied from last month, filling only the categories still unset"
            ),
            i(
                "CSV 改成按凭证导出（带 Entry ID），回导按凭证合并、重复导入幂等；转账与期初也进 CSV",
                "CSV now exports per voucher with an Entry ID column and merges by it on import; transfers and opening balances are included"
            ),
            i(
                "周期规则进同步包，统计页跟随首页的维度与标签筛选",
                "Recurring rules travel in the sync snapshot, and the stats page follows the home page filter"
            )
        )),
        Entry("3.2", "2026-11-28", listOf(
            i(
                "多账本：一本账一套账户、科目与凭证，各自独立成库，可在设置页切换、新建、重命名、删除",
                "Multiple books: each book keeps its own accounts, categories and vouchers in its own database, switchable from Settings"
            ),
            i(
                "修复：新建账本会重复迁移旧记录（一次性迁移的标记改为全局保存）",
                "Fixed: a new book re-imported the legacy records; the one-time migration mark is now stored globally"
            ),
            i(
                "修复：英文界面下报表页「账户余额」的分组名与内置账户名",
                "Fixed: the English account balances on the reports page — plural group names and translated built-in accounts"
            ),
            i(
                "修复：空账本跑自检会误报失败",
                "Fixed: the self test reported a failure on an empty book"
            )
        )),
        Entry("3.1", "2026-11-28", listOf(
            i(
                "数据层换成严格复式的 SQLite：每条记录都是一张借贷平衡的凭证，余额由分录算出",
                "Strict double-entry on SQLite: every record is a balanced voucher, so balances are derived from postings"
            ),
            i(
                "账户与科目分开维护，可重命名与归档",
                "Accounts and categories are managed separately, and can be renamed or archived"
            ),
            i(
                "转账：两个账户之间直接划转，两侧同时变化，净资产不变",
                "Transfers move money between two accounts without touching net assets"
            ),
            i(
                "期初余额：为资产/负债账户设定起始余额，差额计入权益",
                "Opening balances: set a starting balance for an asset or liability account, with the difference posted to equity"
            ),
            i(
                "报表：净资产、试算平衡、会计等式与账户余额，一次看清账本是否对得上",
                "Reports: net assets, trial balance, the accounting equation and account balances in one place"
            ),
            i(
                "维度：记账时可标注项目与商户，首页可按维度筛选",
                "Dimensions: tag records with a project and a merchant, then filter the home page by dimension"
            ),
            i(
                "按科目预算：每个支出科目可有自己的月度额度，首页按科目显示进度",
                "Per-category budgets: each expense category can carry its own monthly limit, with progress on the home page"
            ),
            i(
                "周期记账：每月固定收支到期自动补记，凭证日期取到期日",
                "Recurring entries: monthly fixed items post automatically on their due date"
            ),
            i(
                "回收站：误删的记录可以撤回",
                "Recycle bin: a deleted record can be restored"
            )
        )),
        Entry("3.0", "2026-11-27", listOf(
            i(
                "全部用户可见文本统一为「去人称、术语化」风格，规则见 docs/COPY_STYLE.md",
                "All user-facing copy now follows one de-personalised, terminology-first style; rules live in docs/COPY_STYLE.md"
            ),
            i(
                "操作文案由口语改为术语：新建记录、未配置、服务器端点",
                "Interface wording moves from colloquial to terminology: new record, not configured, endpoint"
            ),
            i(
                "分类名称更新：休闲 / 居住 / 医疗 / 教育；Leisure / Housing / Medical / Education",
                "Category names updated to Leisure, Housing, Medical and Education"
            )
        )),
        Entry("2.9", "2026-11-27", listOf(
            i(
                "「关于」文案去掉第二人称，英文改用被动语态",
                "The About copy no longer addresses the reader in the second person; English uses passive voice"
            )
        )),
        Entry("2.8", "2026-11-27", listOf(
            i(
                "金额输入框获得焦点时收起“0.00”提示，不再和光标叠在一起；失焦且为空时再显示",
                "The 0.00 placeholder in the amount field now hides while the field is focused and comes back when it is empty and unfocused"
            )
        )),
        Entry("2.7", "2026-11-26", listOf(
            i(
                "修复收支切换按钮的“双弧”：选中段的填充原来缩在描边里，两端各出现两圈线，现在填充与描边贴齐",
                "Fixed the expense/income switch showing two concentric arcs at both ends; the selected fill now sits flush with the outline"
            )
        )),
        Entry("2.6", "2026-11-26", listOf(
            i(
                "顶部改成可收起的大标题栏：滚动时大标题收成小标题，副标题先淡出",
                "A collapsing large top app bar: the big title shrinks into a small one as you scroll, subtitle fades out first"
            ),
            i(
                "金额和大标题用上了 700 字重，数字更抓眼",
                "Amounts and the big title use a 700 weight so the numbers grab the eye"
            ),
            i(
                "首页 hero 卡片圆角改成 28dp、留白加大，「设置预算」变成可点的 chip",
                "The hero card uses 28dp corners with more breathing room, and setting a budget is now a tappable chip"
            ),
            i(
                "收入与结余拆成两张独立的色块，动态配色多用了两族颜色",
                "Income and balance are two separate tonal surfaces, so the dynamic palette gets more roles in play"
            ),
            i(
                "列表改成三行结构，日期栏加大加深，形状不再是清一色胶囊",
                "List rows follow the three-line structure, day headers are larger, and shapes are no longer all capsules"
            )
        )),
        Entry("2.5", "2026-11-26", listOf(
            i(
                "中文有了自己的字体：打包 Noto Sans SC，不再回退到 ROM 自带的系统字体，中英文终于是一套字",
                "Chinese now uses a bundled Noto Sans SC instead of the ROM's system font, so Chinese and Latin finally match"
            ),
            i(
                "设置页加上前置图标，分隔线按 M3 习惯从文字起点缩进",
                "Settings rows have leading icons, with M3-style inset dividers"
            ),
            i(
                "修复：桌面图标的名字不跟随系统语言（之前无论系统语言都是「记账本」）",
                "Fixed: the launcher label ignored the system language and was always Chinese"
            ),
            i(
                "修复：收支切换按钮的圆角只在最外侧，不再像浮在描边外面",
                "Fixed: the expense/income segmented button is rounded only on the outer edge"
            ),
            i(
                "首页列表改成平铺：不再每笔账一个卡片，页面不再是「一堆积木」",
                "The recent list is flat now instead of one rounded card per entry"
            )
        )),
        Entry("2.4", "2026-11-26", listOf(
            i(
                "字体换成打包进 APK 的 Roboto（原来用的是系统 sans-serif，这台机器上被 ROM 换成了别的字）",
                "Typography now uses a bundled Roboto instead of the system sans-serif, which this ROM replaces"
            ),
            i(
                "字重回到 M3 规范：标题/标签用 Medium(500)，正文/大数字用 Regular(400)，不再整片 Bold",
                "Weights follow M3 again: Medium (500) for titles and labels, Regular (400) for body and display text"
            ),
            i(
                "组件度量对齐：分段按钮、32dp filter chip、72dp 列表行、56dp 输入框、outlined 月份切换器",
                "Component metrics aligned: segmented button, 32dp filter chips, 72dp list rows, 56dp text fields, outlined month switcher"
            ),
            i(
                "编辑页改成全屏目的地，底部导航在编辑时收起",
                "The editor is a full-screen destination now, so the bottom navigation hides while editing"
            ),
            i(
                "分类图标换成 Material Symbols；徽章用不透明的容器色，图表用更亮的一档",
                "Category icons are Material Symbols; badges use opaque container tones and charts a lighter step"
            )
        )),
        Entry("2.3", "2026-11-26", listOf(
            i(
                "修复 2.2 的闪退：从 FAB 或记录行打开编辑页时，过渡动画结束那一刻会因「子 View 仍有父容器」抛异常，编辑页根本进不去",
                "Fixes the 2.2 crash on opening the editor: the transition threw an exception at the end because the moving view still had a parent, so the editor never appeared"
            ),
            i(
                "修复后「加一笔」恢复可用：FAB / 记录行 → 编辑页的 container transform 正常播完并停在编辑页",
                "Adding an entry works again: the container transform from FAB or a record row completes and settles on the editor"
            )
        )),
        Entry("2.2", "2026-11-26", listOf(
            i(
                "container transform 重做：不再是缩放色块的障眼法，改为按最终尺寸布局目标页面、用可动画的圆角矩形路径裁切逐帧揭示",
                "Container transform rebuilt: the destination page is laid out at final size and revealed by an animated rounded-rect clip path"
            ),
            i(
                "消除非等比缩放：矩形四边与圆角独立插值，FAB（56dp 方形）长到全屏时圆角不再被压成椭圆",
                "No more non-uniform scaling: edges and corner radius interpolate independently, so corners stay circular"
            ),
            i(
                "目标内容在过渡中淡入参与裁切（t 0.25→0.70），源元素（FAB/记录行）同时淡出",
                "Destination content fades in while clipped (t 0.25 to 0.70); the source element fades out"
            ),
            i(
                "FAB 增加按压缩放反馈；动画期间重复点击会被忽略，避免图层叠加",
                "FAB press feedback; taps during a transition are ignored so layers can't stack up"
            )
        )),
        Entry("2.1", "2026-11-26", listOf(
            i(
                "动效换成 M3 motion tokens：规范的四条缓动曲线 + 时长阶梯，不再用\"感觉差不多\"的插值器",
                "Motion now uses M3 motion tokens: the four spec easing curves plus the duration ladder"
            ),
            i(
                "新增 container transform：FAB / 记录行 → 编辑页会从那个矩形\"长\"成全屏，返回时缩回去（缩放 + 圆角 + 配色三路插值）",
                "Container transform: FAB / list rows grow into the editor and shrink back on return (scale + corner radius + color interpolation)"
            ),
            i(
                "Tab 切换改成 fade through（旧页 90ms 淡出，新页 92%→100% 放大淡入）",
                "Tab switching is now fade through (90ms fade out, new page scales 92% to 100%)"
            ),
            i(
                "前进/后退改成 shared axis X（24dp 横向位移）",
                "Forward/back navigation uses shared axis X (24dp horizontal shift)"
            ),
            i(
                "弹窗改成淡入 + 90%→100% 放大，退出更快",
                "Dialogs fade in with a 90% to 100% scale and exit faster"
            ),
            i(
                "导航指示器、分类 chip、记录列表加入微交互（缩放入场/级联淡入）",
                "Micro-interactions: nav indicator scale-in, chip feedback, staggered list entrance"
            ),
            i(
                "尊重系统「移除动画」设置：关闭后所有过渡退化为瞬切，时长也跟随系统倍率",
                "Respects the system remove-animations setting; durations follow the system scale"
            )
        )),
        Entry("2.0", "2026-11-26", listOf(
            i(
                "色板改成真 Material You：Android 12+ 直接读系统 Monet 色阶（accent1/2/3、neutral1/2 共 65 档），按亮度反推 15 个 M3 角色，跟随壁纸",
                "Real Material You palette: reads the system Monet ramps (65 tones) on Android 12+ and maps them to the 15 M3 roles, following your wallpaper"
            ),
            i(
                "排版收口到 M3 的 15 个角色（原散落 21 种字号），补齐规范行高与字距",
                "Type scale collapsed to the 15 M3 roles (was 21 ad-hoc sizes), with proper line heights and letter spacing"
            ),
            i(
                "形状收口到 4/8/12/16/28：卡片 12、FAB 16、对话框 28，原先混用 7 种半径",
                "Shape scale now 4/8/12/16/28: cards 12, FAB 16, dialogs 28 (was 7 mixed radii)"
            ),
            i(
                "surface 扩成 5 级容器，层次靠色调差而不是阴影；状态层统一到规范值",
                "Five surface container levels, hierarchy via tonal difference instead of shadows; state layers use spec opacities"
            ),
            i(
                "组件按 M3 重做：分类改为 8dp filter chip、输入框改 4dp outlined、主按钮 40dp、导航指示器 64×32 且选中不再加粗",
                "M3 component pass: filter chips, outlined fields, 40dp buttons, 64x32 nav indicator without bold labels"
            ),
            i(
                "12 个分类 emoji 全部替换为 24dp 矢量图标，箭头不再用文字符号",
                "All 12 category emoji replaced with 24dp vector icons; glyph arrows replaced with real icons"
            ),
            i(
                "页面切换加入淡入 + 上移动效",
                "Added fade + slide page transitions"
            )
        )),
        Entry("1.2", "2026-11-26", listOf(
            i(
                "CSV 导入/导出改为兼容 Sprouts 格式（UTF-16LE、制表符、19 列），两边可以互导",
                "CSV import/export now compatible with Sprouts (UTF-16LE, tab-separated, 19 columns)"
            ),
            i(
                "新增 WebDAV 双向同步：按修改时间取新，删除用墓碑防止旧设备复活",
                "New two-way WebDAV sync: newest wins, deletions use tombstones so stale devices can't resurrect them"
            ),
            i(
                "服务器目录不存在时自动 MKCOL 建目录（裸 socket 实现，绕开 HttpURLConnection 的方法限制）",
                "Auto-creates missing folders via MKCOL (raw socket, bypassing HttpURLConnection's method whitelist)"
            ),
            i(
                "修复导入时误吞真实重复记录：改为按出现次数去重，重复导入仍幂等",
                "Fixed import dropping real duplicate entries: dedupe by occurrence count, still idempotent on re-import"
            ),
            i(
                "记录新增修改时间与删除标记，老数据自动迁移",
                "Records gained updatedAt/deleted fields; existing data migrates automatically"
            )
        )),
        Entry("1.1", "2026-11-26", listOf(
            i(
                "全部弹窗改为 Material You 样式：28dp 圆角、色调容器、主色文字按钮，删除/清空等危险操作用红色",
                "All dialogs rebuilt in Material You style: 28dp corners, tonal surface, primary text buttons, red for destructive actions"
            ),
            i(
                "新增自绘日历选择器，替换系统 DatePickerDialog（原版是方角灰底 + 大写 CANCEL/OK）",
                "New hand-drawn calendar picker replacing the dated system DatePickerDialog"
            ),
            i(
                "修复保存按钮高度被压成一行文字的问题",
                "Fixed the Save button collapsing to a single text line"
            ),
            i(
                "修复系统切换深/浅色后界面颜色不刷新的问题",
                "Fixed UI not refreshing after switching system dark/light mode"
            ),
            i(
                "提升深色模式下卡片与背景的对比度",
                "Improved card/background contrast in dark mode"
            ),
            i(
                "新增应用内更新日志入口，关于页显示真实版本号",
                "Added in-app changelog; About now shows the real version name"
            )
        )),
        Entry("1.0", "2026-11-26", listOf(
            i(
                "首个版本：支出/收入记账、12 个分类、按天分组的账单列表",
                "First release: expense/income entries, 12 categories, day-grouped list"
            ),
            i(
                "月度预算与进度提醒、分类环形图、近 6 个月趋势",
                "Monthly budget with progress alerts, category donut chart, 6-month trend"
            ),
            i(
                "CSV 导出、中英双语切换、自动深色模式",
                "CSV export, Chinese/English toggle, automatic dark mode"
            ),
            i(
                "自适应图标：渐变背景 + 硬币前景 + 单色主题图标",
                "Adaptive icon: gradient background, coin foreground, monochrome layer"
            )
        ))
    )

    fun latest(): Entry = entries.first()
}
