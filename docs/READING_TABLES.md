# 维度搜索：读音表与算法（3.82）

维度选择器（Project / Merchant / Tags）的搜索不依赖网络或运行时词典，用的是一张
很小的 **per-character 读音表**：

| 文件 | 内容 | 字符数 | 读音数 | LF 字节 | APK 内 deflate |
|---|---|---|---:|---:|---:|
| `app/src/main/assets/dim_zh.tsv` | 汉字 → 拼音（去声调） | 7,909 | 10,473 | 112,930 | ~60.5 KB |
| `app/src/main/assets/dim_ja.tsv` | 汉字 → 罗马字（Kanjidic2 on/kun） | 3,120 | 11,521 | 86,775 | ~39.9 KB |

APK 因此从 11,092 KB 增到 **11,212 KB**（+120 KB，含代码 / dex 变化）。
Windows 工作区如果 checkout 成 CRLF，表会大约多 8 KB，但不影响读取。

> 表放在 `assets/` **根目录**而不是 `assets/readings/` 子目录：Windows 的 aapt2
> 会把 `-A` 下面的子目录写成 `assets/readings\zh.tsv`（反斜杠 entry），
> `AssetManager.open("readings/zh.tsv")` 打不开。`build.ps1` 已用 `-A` 把 assets
> 打进 APK；`DimensionSearch.kt` 读根目录的 `dim_zh.tsv` / `dim_ja.tsv`。

## 数据来源与许可

| 来源 | 版本 / 文件 | SHA-256 | 许可 |
|---|---|---|---|
| [Kanjidic2](https://www.edrdg.org/kanjidic/kanjidic2.xml.gz) | database_version `2026-353`（2026-12-19） | `46b6cff0…3f3574` | EDRDG General Dictionary Licence = **CC BY-SA 4.0** |
| [pinyin-data](https://github.com/mozillazg/pinyin-data) `kMandarin_8105.txt` | master @ 2026-12-20 | `3538219d…5f76` | MIT |
| pinyin-data `kHanyuPinyin.txt` | 同上 | `edb91d53…7504` | MIT |
| [jieba](https://github.com/fxsjy/jieba) `dict.txt`（单字频次） | master @ 2026-12-20 | `7197c321…12a8` | MIT |

- 日文表来自 **Kanjidic2** 的 `ja_on` / `ja_kun` 读音（不含 `nanori` 人名读法），
  构建时用假名→Hepburn 转成 ASCII，再做归一化（见下）。派生表 `dim_ja.tsv`
  按 EDRDG 的 CC BY-SA 4.0 提供；使用时保留本说明与 EDRDG attribution：
  **Kanjidic2 © Electronic Dictionary Research and Development Group (EDRDG),
  used under CC BY-SA 4.0.** 完整许可原文见 [legal/CC-BY-SA-4.0.txt](../legal/CC-BY-SA-4.0.txt)；
  组件级归属见 [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md)。
- 中文表来自 pinyin-data 的 8105 常用字（`kMandarin_8105`）并合并
  `kHanyuPinyin` 的多音字读音；`jieba` 的单字频次只用于 **同名分时的常用度排序**。
  这两项是 MIT；派生表 `dim_zh.tsv` 保留该许可与 attribution。
- 原始数据不提交（`tools/data/` 已 gitignore）；可按下表 URL 下载到
  `tools/data/` 后运行 `python tools/build_reading_tables.py` 重新生成。
  源文件更新时请同步更新本文件的版本 / 哈希。

## 文件格式

UTF-8 TSV，`#` 开头为注释；每行：

```
<单个汉字>\t<常用度 rank；越小越常用>\t<读音1>,<读音2>,...
```

例：

```
学	63	kaku,mana,manahu
橋	553	kyo,hasi
```

- 只收 BMP 汉字（Kotlin 侧按 UTF-16 `Char` 查表）；8105 表中 196 个扩展 B 字跳过。
- 日文读音：Kanjidic2 的 `た.べる` 会存 **词干 `ta` 和完整形 `taberu`**；
  与后面的假名 token 结合时（食べ放題 = 食 ta + べ be + 放 ho + 題 tai）能对齐
  `tabehoudai`。`学校` 的 `がく`/`こう` 存为 `kaku`/`ko`，DP 与促音编辑距离处理
  `gakkou`。
- 中文读音：去声调（`ā→a`）、`ü/v→u`；首字母由运行时从读音推导，例如
  `shan → sh / s`（所以 `mass` 能匹配 马鞍山市）。
- 常用度：日文用 Kanjidic2 `freq`（没有的落到 grade / JLPT 的估算值）；中文用
  jieba 单字频次序。它只在编辑距离相同时作为 tie-break，不替代整词匹配分。

## 搜索算法（`SearchCore.kt`，纯 Kotlin）

1. **原文直接匹配**：NFKC + 小写 + 去标点后，名字等于 / 前缀 / 包含 query 分别
   加最高权重；中文、假名、拉丁都能直接搜。
2. **罗马字 DP**：中文与日文是两条独立分支（不能把中文的 `zh/ch/sh` 或拼音声调
   混进日语规则）。把名字切成 token：汉字→该字读音候选；连续假名→假名罗马字；
   连续拉丁/数字→原文；缺失读法的字跳过（仍可用原文直接搜）。
   对每个 token 的候选读音做标准编辑距离 DP，允许「每个字选一个读音」的任意
   拼接，并允许匹配候选的**前缀** —— 所以多字词能命中，如：
   - `学校` ← `gakkou` / `gakkoo` / `gakou`（`kaku`+`ko`；清浊统一、长音合并）
   - `東京` ← `toukyou` / `tokyo`
   - `食べ放題` ← `tabehoudai`
   - `橋` ← `hashi` / `kyou`
   - `ハンバーガー` ← `hanbaagaa`（假名 run 罗马字）
   - 马鞍山市 ← `maanshan` / `mashan` / `mass`（全拼 + 首字母混选）
   - 青岛云裳羽衣… ← `qingdao` / `qdys`；typo `qingdap` 仍排第一。
3. **归一化**：
   - 中文：去声调、`ü/v/u:`→`u`、只留 a-z。
   - 日文：去长音符号；`shi/si`、`chi/ti`、`tsu/tu`、`fu/hu`、`ji/zi` 等 Hepburn
     统一；清浊/半浊统一成清音（ga/ka 等）；`ou/oo/uu/...` 长音合并。促音不全局
     折叠（否则 `zzzz` 会变成 `z` 误匹配），交给编辑距离；`gakkou`↔`kaku+ko`
     仍只差 1。
   - 两条查询归一化各算一次，取两条 DP 中距离最小者。
4. **typo / 无匹配**：**不**自动改写输入；所有条目按编辑距离从小到大，同分按常用度
   再按原顺序。若没有任何直接匹配且最小距离 > 1，列表上方显示
   `No exact match · closest names`；`None` / `Add` 永远置顶，仍可直接新增。
5. **性能**：列表在打开时 `prepare()` 一次（每字读音候选 / 原文归一化 / 常用度），
   之后每次按键只跑 DP；几十到几百个维度不需要异步或索引结构。

## 明确不做 / 已知限制

- **只做 per-character 读音，不做词级读音词典**（用户明确说日文汉字词/店名不用
  一步到位）。汉字词、尤其日文店名/人名的实际读法受语境、连浊、okurigana、
  nanori 影响；DP 能给出候选，但不保证正确读音，也不会补全词级特殊读法。
- 日文 `nanori`（人名读法）没有收；日文名字以常用音读/训读参与匹配。
- 中文按 8105 常用字；极少数扩展 B / 生僻字没有读音，只能用原文直接搜。
- 多音字读音取自 `kHanyuPinyin` 的并集；未列出的方言 / 古音不支持。
- 没有「模糊音的语义等价」（如 n/l、前后鼻音）、没有词频语言模型；排序是编辑
  距离 + 首字母 + 常用度的启发式，不是拼音输入法级别。
- 读音表来自 2026-12-20 下载的快照；升级源数据后需要重跑构建脚本并复核测试。
