# 更新日志

版本号规则：`versionName` 采用 `MAJOR.MINOR`，每次发布 `versionCode` +1。

## [3.2] — 2026-11-28 · versionCode 16

### 新增：多账本

一本账 = 一套完整的账户、科目与凭证，各自独立成库（`coinbook-<id>.db`）。
设置页「账本」可切换、新建、重命名、删除：

- 现有数据自动成为「默认账本」，新账本从空账开始（账户与科目按默认树重建）
- 切换即换库，各账本的报表、预算、周期规则互不影响
- 删除账本会连库文件一起删除；删到一本不剩时重建默认账本
- 同步快照带上账本 id，导入时拒绝把别的账本的数据合并进来

### 修复

- **新建账本会重复迁移旧数据**：v1 一次性迁移的标记原本存在每本库的 `meta` 表里，
  新建的库标记为空、于是又把 `records.json` 导入了一遍（实测重复 683 条）。
  标记改为全局保存，并兼容读取旧库里的标记
- **报表页「账户余额」的英文**：分组标题用了单数（`Asset` / `Liability`），
  内置账户名仍是中文；现在是 `Assets` / `Liabilities` / `Equity` 与
  `Cash` / `WeChat` / `Alipay` / `Bank card` / `Credit card` / `Loan` / `Opening balance`
- **空账本的自检误报**：自检原本要求凭证非空，新账本必然为空、会亮 FAIL；
  改为只验证可读，并在日志里带上当前账本名

## [3.1] — 2026-11-28 · versionCode 15

### 变更：账本从「一行记录」改成严格复式

存储从单文件 JSON 换成 SQLite，每条记录都是一张**借贷平衡的凭证**，账户余额和净资产
从分录算出来，账本第一次可以自我核对。旧数据在首次启动时一次性迁移，逐月金额无一变动
（683 条记录，diff 0）。

- **账户与科目**：数据层同一张 `accounts` 表、五类科目，界面上分成「科目」（支出/收入）
  与「账户」（资产/负债）两组；可改名、归档，有分录引用时不物理删除
- **转账**：两个账户之间直接划转（借转入 / 贷转出），两侧同时变化、净资产不变；
  资产→负债（还信用卡）两边都减，负债→资产（借入）两边都增
- **期初余额**：给资产/负债账户输入**目标余额**，差额计入权益「期初余额」；同一个数重复
  保存不产生凭证
- **报表**（底部导航新增一项）：净资产、试算平衡（借方合计 = 贷方合计）、会计等式
  （资产 − 负债 = 权益 + 收支结余）、账户余额；两条不变式不成立会直接标红
- **维度**：记账时可标注项目与商户（挂在科目那条分录腿上），首页可按维度筛选，
  「账户与科目」页可新增、改名、归档、恢复
- **按科目预算**：每个支出科目可有自己的月度额度，首页进度按「已设科目的额度合计 /
  这些科目的已花」计算，另有一张按科目的进度卡；一个都没设时沿用旧的单一总额
- **周期记账**：每月固定收支到期自动补记（凭证日期取**到期日**），支持分期（期数记满即
  停）、暂停与删除
- **回收站**：删除仍是红字冲销，被冲销的原件可在报表页「回收站」里撤回
- **金额格式**：负号统一放在货币符号前（`-¥1,027.69`）

### 已知限制

- 周期规则只支持「每月同一日」，没有每周/每年，也不能编辑（只能删了重建）
- 维度同时只能筛一个值；统计页与报表还没跟维度筛选联动
- CSV 仍是按「记录」导出，按凭证导出/回导（带 `entryId`）留到下一版

## [3.0] — 2026-11-27 · versionCode 14

### 变更：文案风格基线

用户可见文本统一为「硬核、克制、去人称、术语化」，规则落成 `docs/COPY_STYLE.md`：

- **去人称**：不出现「你 / 您 / you / your」。操作提示用动词短语
  （`点击 + 新建记录` / `Tap + to create one`），不写「你可以…」这类叙事句
- **术语化**：`记一笔` → `新建记录`、`本地` → `离线`、`地址` → `服务器地址 / endpoint`、
  `没填` → `未配置`；分类名同步升级（娱乐→休闲、居家→居住、健康→医疗、学习→教育；
  Fun/Home/Health/Learning → Leisure/Housing/Medical/Education）
- **节奏**：短句、名词化、中英句数一一对应；中文不用感叹号，英文句首大写（非 Title Case）
- **错误提示陈述事实**，不命令用户：`金额无效` / `Invalid amount`
- **关于页**按新风格重写成「标题 + 两句」，中英严格对应：
  数据仅保留于本设备；网络访问严格限于 WebDAV 同步，且仅连接已配置的服务器地址

历史更新日志保留原貌（作为开发记录），新条目按本风格撰写。

## [2.9] — 2026-11-27 · versionCode 13

### 变更

- **「关于」文案去掉第二人称**：中文改为「数据默认只存在这台设备上；只有配置 WebDAV
  同步后才会联网，且只连填写的地址。」；英文改成被动语态、不出现 you
  （`Networking is enabled only when WebDAV sync is set up, and only to the address
  that was entered.`）。空状态里的 `Tap + to add your first one` 一并改为
  `Tap + to add the first one`

## [2.8] — 2026-11-27 · versionCode 12

### 变更

- **金额输入框聚焦时收起 `0.00` 占位**：它是 38sp 的提示文字，和输入内容同尺寸，
  光标进来后还留在中间，和闪烁的光标互相打架。现在获得焦点即隐藏，
  失焦且内容仍为空时再放回来（卡片高度不变，空输入框仍按一行字高测量）

## [2.7] — 2026-11-26 · versionCode 11

### 修复

- **收支分段按钮的「双弧」**：选中段的填充原来内缩在 1dp 描边里，外框圆弧（20dp）与
  填充圆弧（19dp）成了两道同心弧，中间还夹一条白缝——放大看就是"一个胶囊塞进另一个胶囊"，
  两端各有两圈线，所以怎么调颜色都觉得怪。
  M3 的做法是填充与描边**贴齐**、描边压在填充之上。改成 `FrameLayout`：底层是两段文本行，
  上层是只画描边的 View，填充可以贴到边而外框仍是清晰一条线；填充圆角与容器同值（20dp），
  两侧各只剩一条弧，靠中线一侧仍是直角

## [2.6] — 2026-11-26 · versionCode 10

### 变更：层级与形状语法

2.5 解决了「字体对不对」，这一版解决「层级够不够」——上一版整页只有一种字号重量、
一种容器色、一种圆角，看起来平。

- **可收起的 LargeTopAppBar**：展开 148dp（带副标题）/ 112dp（仅标题），收起 64dp；
  标题 DisplaySmall 36 → 22，副标题在前 40% 淡出。AppBar 与底部导航一样是
  叠在内容上的浮层，收起时不会引起重排（滚动 72dp 完成收合）
- **补回 700 字重**：`txt(..., heavy = true)`；hero 金额 45/700、列表金额 16/700、
  大标题 700。M3 的正文角色里没有 700，所以做成显式开关而非默认
- **首页 hero 卡片**：M(12) → **XL(28)** 圆角、内边距 24dp、金额升到 DisplayMedium；
  「设置预算」从一段正文改成 **AssistChip**（32dp、8dp 圆角、1dp 描边、按下缩放反馈）
- **动态色多用了两族**：收入 / 结余拆成两块 tonal tile
  （`secondaryContainer` / `tertiaryContainer`）。之前全 App 只有 primary 与 secondary
- **列表三行结构**：88dp 行高（headline 16/500、supporting 14/400、trailing 16/700），
  日期栏 12→14 且从 `onSurfaceVariant` 提到 `onSurface`
- **形状梯度**：月份切换器 FULL→M(12)、设置卡片 M(12)→L(16)，
  与 chip S(8)、FAB L(16)、对话框 XL(28) 形成可辨的五档

## [2.5] — 2026-11-26 · versionCode 9

### 新增

- **中文界面有了自己的字体**：打包 Noto Sans SC（GB2312 一级字库 3755 字 + 标点 + 货币符号，
  400/500 两档）。之前 Roboto 没有 CJK 字形，中文会回退到系统 `sans-serif`，
  而这台设备的 `fonts.xml` 把它指向 ROM 自带的 `SysFont`——中英文像两个 App 拼在一起。
  实现上 API 29+ 用 `Typeface.CustomFallbackBuilder` 串成「Roboto → Noto Sans SC」，
  拉丁取 Roboto、缺字回退 Noto；API 26–28 没有多家族回退 API，直接用 Noto
- **设置页加上前置图标**（语言 / 货币 / 预算 / 导出 / 导入 / 清空 / 服务器 / 同步 / 更新日志），
  全部来自 Material Symbols Outlined，分隔线按 M3 习惯从文字起点缩进

### 修复

- **launcher 上的应用名不跟随系统语言**：`values/strings.xml` 里 `app_name` 直接写死
  了「记账本」，系统语言是 en 时拿到的仍是中文。现在默认 `Coinbook`，
  `values-zh` 提供「记账本」
- **分段按钮的圆角不对**：选中段的胶囊两端都做了圆角，还骑在 1dp 描边外面，看起来"糊了一层"。
  M3 的规矩是只在外侧跟随胶囊、靠分隔线一侧是直角，且整体内缩在描边里

### 变更

- **首页列表改成平铺**：原来每笔账都是一个圆角卡片，整页像一堆积木叠在一起，
  又碎又重。现在不给单行套容器，靠 72dp 行高 + 留白分隔，颜色只留在分类徽章上
- APK 1.1 MB → **2.7 MB**，增量基本是中文子集字体（2.3 MB）

### 工具

- `tools/subset_cjk_font.py`：用 fontTools 把 Noto Sans SC 变量字体实例化 + 子集化
  （字符集 = GB2312；`--full` 可带上二级字库）。只在改字表时需要跑一次
- `tools/fetch_material_icons.py`：分类图标与 UI 图标统一从 Material Symbols 生成
- `tools/crop_region.py`：截图局部放大，用来核对 1dp 级别的渲染细节

## [2.4] — 2026-11-26 · versionCode 8

### 变更：一次「像不像 Material You」的返工

2.0 说「按规格生成」，但实际只有颜色和形状对上了；**字体、组件度量、图标**这三处仍是"照着样子拼"。
这版从观感层重做：

- **字体**：把 Roboto 400/500 打进 APK（`res/font/`），不再依赖系统 `sans-serif`。
  这台设备的 sans-serif 被 ROM 换成了 `SysFont`，跟 Google 手机上看到的不是同一套字，
  M3 的观感有一半落在这里
- **字重**：M3 的强调是 Medium(500)，不是 Bold(700)。原来 Title/Label 全渲染成 700，
  那是 Material 2 的粗黑；现在只有 Title M/S 与 Label* 用 500，Display/Headline/Body 一律 400
- **组件度量**：
  - 类型切换 → 真正的 M3 segmented button（1dp 描边 + 段间分隔线 + `secondaryContainer` 选中，40dp 高）
  - filter chip 36→**32dp**、标签改 LabelLarge(14/500)、图标 16→18dp、选中去掉描边
  - 列表行最小高度 **72dp**；对话框输入框 **56dp**（原约 44dp）
  - 月份切换从"自带底色的长胶囊"改成 **outlined** 容器，视觉焦点让给金额
  - 图标按钮触摸区 38×34 → 40×40（图标 24dp）
  - 底部导航选中标签改用 `onSurface`（M3 规范；`onSecondaryContainer` 是给指示器图标的）
- **编辑页改成全屏目的地**：底部导航在编辑页收起——M3 里 bottom nav 只属于顶层目的地。
  导航栏同时改为**叠在内容上的浮层**（原来占一行高度），因此隐藏它不会引起内容重排，
  容器变换的几何也保持稳定
- **图标**：12 个分类图标换成 **Material Symbols Outlined**，由
  `tools/fetch_category_icons.py` 从官方仓库生成（960 网格 → Android vector）。
  原来「学习」是个实心方块、「其他」是个四角星，一眼就是占位图
- **分类色**：
  - 徽章底色改成**不透明**的 tone 90/30 容器色。原来是前景色 14% 透明度叠上去，
    在深色底上发灰发脏
  - 图表（环形图 / 占比条）另取更亮的一档 tone 60/70：tone 40 的橙在 HSV 里就是棕色，
    大面积填色会显得浑浊

### 代价

- APK 从 750 KB 涨到 **1.1 MB**，增量全部是字体（Roboto 两个静态字重）；
  PyPI 不通，做不了字形子集，等有网了可以把中文/西里尔字形裁掉，能省 2/3

## [2.3] — 2026-11-26 · versionCode 7

### 修复

- **2.2 的致命崩溃（编辑页进不去）**：从 FAB 或记录行打开编辑页，过渡动画播完那一刻必崩：

  ```
  java.lang.IllegalStateException: The specified child already has a parent.
  You must call removeView() on the child's parent first.
      at dev.m.coinbook.MainActivity$containerTransform$2.onAnimationEnd(MainActivity.kt:439)
  ```

  原因：`containerTransform` 结束时先把 `MorphContainer` 从 `host` 摘下，但被裁切的页面
  （`moving`）仍是 `morph` 的子 View，父子关系没解除；紧接着 `host.addView(moving)` 就抛异常。
  结果是 2.2 里**「加一笔」这个主流程完全不可用**（长按删除、点记录编辑同样走这条路径）。

  修复：重新挂载前先把自己从 `morph` 上摘下来（`(moving.parent as? ViewGroup)?.removeView(moving)`）。

  验证：装机后 FAB 打开编辑页、返回，进程 PID 不变、`logcat -s AndroidRuntime:E` 无输出。

### 其他

- **新增 Windows 侧构建链**（`build.ps1`）：与 `build.sh` 同一套 8 步（aapt2 → javac →
  kotlinc → d8 → zip → zipalign → apksigner），产物同为约 750 KB，单次约 19 秒；
  工具链放在机器级目录 `C:\ProgramData\coinbook-toolchain`（无需管理员，所有用户可用），
  详见 README「Windows 构建」

## [2.2] — 2026-11-26 · versionCode 6

### 变更：container transform 重做

2.1 的实现其实是"缩放一个色块"的障眼法，有三个硬伤：目标内容在动画前半段根本不存在、
非等比缩放把 16dp 圆角压成椭圆、源元素瞬间消失。这次换成真正的做法：

- 新增 `MorphContainer`（`Morph.kt`）：子 View 按**最终尺寸**正常布局，`dispatchDraw` 里用
  `Path.addRoundRect` + `clipPath` 逐帧裁切
- 矩形**四边与圆角独立插值**，不再用 `scaleX/scaleY`，圆角不会被缩放放大（也不需要除以缩放来抵消）
- 目标内容在 `t 0.25 → 0.70` 淡入，源元素（FAB / 记录行）在 `t 0 → 0.3` 淡出
- 返回时裁切的是当前编辑页，缩小到 FAB 位置、内容淡出后露出首页

### 其他

- FAB 增加按压缩放反馈（按下 0.94，抬起回弹）
- 过渡期间重复点击会被忽略，避免叠层

### 验证

慢放 8 倍（400ms × 8）下打点记录几何量：

```
t=0.00 rect=[995,2169→1162,2336] r=47.6(=16dp) content=0.00
t=0.43 rect=[570,1243→1185,2356] r=27.3        content=0.55
t=1.00 rect=[0,0→1216,2384]      r=0.0         content=1.00
```

起始矩形正是 FAB 的 167×167px（56dp），圆角 47.6px（16dp）线性收敛到 0，全程无非等比形变。

## [2.1] — 2026-11-26 · versionCode 5

### 新增

- **M3 motion tokens**（`Motion.kt`）：四条规范缓动曲线
  （`emphasized` / `emphasizedDecelerate` / `emphasizedAccelerate` / `standard*`）
  + 时长阶梯（100/150/200/250/300/400ms），替换掉原来 `DecelerateInterpolator(1.6f)` + 220ms 这种估出来的值
- **Container transform**：FAB 或记录行 → 编辑页，从该矩形"长"成全屏；返回时缩回 FAB。
  三路插值：缩放、圆角（16/12dp → 0，并除以当前缩放抵消 view 缩放对圆角的影响）、配色（primaryContainer → surface）
- **Fade through**（Tab 切换）：旧页 90ms 淡出，新页延后 90ms 以 92% → 100% 放大淡入
- **Shared axis X**（前进/后退）：新页 24dp 横向进入，旧页反向退 16dp
- **对话框**：淡入 + 90% → 100% 放大（300ms emphasized decelerate），退出 150ms 加速淡出
- **微交互**：导航指示器 0.6 → 1 缩放入场、分类 chip 选中脉冲、记录列表 22ms 级联淡入（上限 240ms）
- **无障碍**：尊重系统「移除动画」开关（`ANIMATOR_DURATION_SCALE = 0` 时全部退化为瞬切），
  时长也按系统倍率缩放（部分 ROM 的 0.5x/2x 会生效）

### 验证

用 `ValueAnimator` 打点实测 container transform：`t` 从 0 → 1 用时 **427ms**（目标 400ms），
缩放 0.137 → 1.0，圆角 346px（视觉 16dp）→ 0，帧间隔呈现"起步快、收尾慢"，符合 emphasizedDecelerate。

## [2.0] — 2026-11-26 · versionCode 4

一次「M3 一致性」重做。1.x 的问题是：**照着 Material You 的样子拼，而不是按规格生成**。

### 变更

- **色板：真动态取色**
  - Android 12+ 读系统 Monet 色阶（`system_accent1/2/3_*`、`system_neutral1/2_*`，共 65 档），
    **按亮度反推 tone**（不猜资源名与 tone 编号的对应关系），再映射到 15 个 M3 角色；
    11 及以下用种子色相合成色阶兜底
  - 颜色从此跟随壁纸：换壁纸，App 主色跟着变
  - 验收：日志实测 tone 30 → `#003FA4`，与 M3 蓝种子深色的 `#00429B` 基本一致
- **排版：21 种字号 → 15 个角色**，并套上 M3 行高与字距（`Type.kt`，旧调用点用 `snap()` 吸附）
- **形状：7 种半径 → 4/8/12/16/28**。卡片 12（原 26）、FAB 16、对话框 28、chip 8、输入框 4
- **层次：surface 扩到 5 级**（lowest/low/container/high/highest），靠色调差而非阴影
- **状态层**统一到规范值（pressed 10%、drag 16%），涟漪不再随手写 0.08/0.18
- **组件重做**
  - 分类选择：垂直「色块 + emoji」→ 横向 **8dp filter chip**（图标 + 文字，选中 `secondaryContainer`）
  - 输入框：四周 16dp 圆角 → **4dp outlined field**（1dp 描边）
  - 主按钮：52dp → **40dp 胶囊**
  - 对话框：24sp 标题 + 主色文字按钮 + 28dp 圆角
  - 底部导航：指示器 58×30 → **64×32**，标签 12sp，**选中不再加粗**（那是 M2 习惯）
- **图标**：12 个分类 emoji 全部换成 24dp 矢量图标；`‹ › ✓` 文字符号换成 chevron/check 图标
- **动效**：页面切换加入淡入 + 10dp 上移（简易 shared axis）

### 修复

- FAB 遮挡设置页最后一行（底部留白 110 → 140dp）
## [1.2] — 2026-11-26 · versionCode 3

### 新增

- **CSV 兼容 Sprouts 格式**：UTF-16LE + BOM、制表符分隔、19 列固定表头、金额形如 `-¥14.9`。
  导入时自动识别编码（UTF-16LE/BE、UTF-8+BOM）与分隔符（tab/逗号），并跳过 `Transfer` 行。
  分类按关键词映射（餐饮/交通/购物/… 中英文词表），认不出来的归「其他」。
- **WebDAV 双向同步**：`设置 → WebDAV 同步`，填服务器地址 + 账号密码即可。
  - 合并策略：同一记录按 `updatedAt` 取较新的一份
  - 删除用**墓碑**（`deleted: true`，保留 90 天），避免旧设备把删掉的记录同步回来
  - 上传遇到 404/409 会自动逐级 `MKCOL` 建目录
- **数据层**：`Record` 增加 `updatedAt` / `deleted`；老数据自动迁移（用 `id` 当时间戳）
- 拆分 `Model.kt`（纯模型，无 Android 依赖），便于脱离设备做单元测试

### 修复

- 导入去重从「键存在即跳过」改为**按出现次数计数**：同一天买两杯同样的奶茶是两笔真实记录，
  原逻辑会把它们吃掉（实测少 27 条）。改后 683 条、金额合计 54002.65 与源文件一致，且重复导入仍幂等。
- 修复 `HttpURLConnection` 不接受 `MKCOL` 方法（抛 `ProtocolException`）导致自动建目录静默失效的问题，
  改为裸 socket 手写请求（支持 http/https，含 SNI）。

### 已知取舍

- 导出时「时间」取自记录 id（毫秒时间戳），导入的历史数据没有真实时刻，统一写 `00:00`
- WebDAV 密码以明文存在 `SharedPreferences`（仅本机应用私有目录）
- 同步冲突只有「时间新者胜」，没有逐字段合并界面

## [1.1] — 2026-11-26 · versionCode 2

### 新增

- **自绘日历选择器**（`DatePicker.kt`）：替换系统 `DatePickerDialog`。原版是方角灰底 + 大写 `CANCEL/OK`，与 App 的 Material You 风格割裂；新版为 28dp 圆角、主色圆形高亮选中日、‹ › 切换月份，并按系统 locale 决定每周从周几开始
- **应用内更新日志**：设置 → 关于 → 更新日志，可查看各版本改动，中英双语随界面语言切换

### 变更

- **全部弹窗改为 Material You 样式**（`Dialogs.kt`）：28dp 圆角、surfaceHigh 色调容器、21sp 标题、圆角填充输入框、主色文字按钮；删除/清空等危险操作用 error 红色
- 语言、货币选择改为带 ✓ 的单选列表
- 深色模式下 `surfaceContainer` / `surfaceHigh` 提亮约一档，改善卡片与背景的层次

### 修复

- 修复保存按钮高度被压成一行文字的问题（`addView` 传入的 `WRAP` 覆盖了按钮自身的 52dp 高度）
- 修复系统切换深/浅色后界面颜色不刷新的问题（`configChanges` 声明了 `uiMode` 却未处理，改为让 Activity 重建）
- 修复日历格子宽度塌成 0 不显示的问题（`gridBox` 漏设 `orientation = VERTICAL`）
- 修复「关于」页版本号与 Manifest 可能不一致的问题，改为运行时从 `PackageManager` 读取

## [1.0] — 2026-11-26 · versionCode 1

### 新增

- 首个版本：支出/收入记账，8 个支出分类 + 4 个收入分类
- 首页：本月支出汇总、收入/结余、按月切换、按天分组的账单列表
- 月度预算：进度条 + 剩余/超支提示，填 0 关闭
- 统计：分类环形图（自绘 Canvas）、分类占比、近 6 个月柱状趋势、日均支出
- CSV 导出（走系统「保存到」，无需存储权限）、中英双语切换、自动深色模式
- Material You 风格：动态取色（Android 12+ 读系统主题色）、圆角卡片、底部导航 + FAB
- 自适应图标：渐变背景 + 硬币前景 + Android 13 单色主题图标
