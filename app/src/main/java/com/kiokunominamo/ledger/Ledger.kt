package com.kiokunominamo.ledger

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.YearMonth

/**
 * 复式记账的核心类型与不变式。**纯 Kotlin，不依赖 Android**，
 * 这样可以用 `tools/test_ledger.ps1` 直接编译跑断言。
 *
 * 符号约定（全部按「该账户的正常方向为正」记）：
 *   EXPENSE / ASSET 借记为正；LIABILITY / EQUITY / INCOME 贷记为正。
 *
 * 于是每个账户的余额直接可读：资产余额正=有钱，负债余额正=欠钱，收入正=本期收入。
 * 平衡校验必须按账户类型带符号求和：`Σ sign(type) · amount == 0`。
 * （早期版本误用「全部借记为正」配这套符号，导致收入合计变负——已修正。）
 */
enum class AccType {
    EXPENSE, INCOME, ASSET, LIABILITY, EQUITY;

    /** 该类账户是否借记为正。 */
    val debitPositive: Boolean get() = this == EXPENSE || this == ASSET

    /** 平衡校验时的符号：借记为正记 +1，贷记为正记 −1。 */
    val balanceSign: Long get() = if (debitPositive) 1L else -1L

    companion object {
        fun of(s: String?): AccType =
            entries.firstOrNull { it.name == s?.trim()?.uppercase() } ?: EXPENSE
    }
}

data class Account(
    val id: Long,
    val name: String,
    val type: AccType,
    val parentId: Long? = null,
    /** 分组节点：只用于归类，不能挂分录。 */
    val isGroup: Boolean = false,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
    /** 旧分类键（food / transport …），用于复用图标与配色；用户自建科目为 null。 */
    val legacyKey: String? = null,
    /** 支付渠道：wechat / alipay / bank / ""（普通账户）。用于提现手续费的默认判定。 */
    val channel: String = "",
    /**
     * 账户币种（ISO 4217）。资产/负债账户按它显示余额；费用/收入科目恒为本位币。
     * v13 之前没有这个概念，老数据一律 CNY。
     */
    val currency: String = BASE_DEFAULT,
    /**
     * 账户分组 key（cash / debit / credit / online / receivable / payable / other）。
     * 仅资产/负债账户使用；只影响记账页的账户 chip 分组与账户列表展示，不影响口径。
     * v3.84 / schema 15 新增；空串按 other 处理。
     */
    val groupKey: String = ""
) {
    val leaf: Boolean get() = !isGroup

    /**
     * Credit card 是一种账户工具，不是静态的会计性质：同一张卡欠款时是负债，
     * 溢缴时是对发卡行的资产。只有叶子账户参与记账。
     */
    val isCreditCard: Boolean
        get() = leaf && AccountGroups.normalize(groupKey) == AccountGroups.CREDIT &&
            (type == AccType.ASSET || type == AccType.LIABILITY)

    /**
     * 记账时所使用的正常方向。信用卡无论余额正负都固定为信用方向（LIABILITY），
     * 不随当前是欠款还是溢缴而翻转；否则消费会随着余额穿过零点突然改变分录方向。
     */
    val ledgerType: AccType get() = if (isCreditCard) AccType.LIABILITY else type

    /** 记账符号：资产 / 费用借记为正，负债 / 权益 / 收入贷记为正；信用卡固定贷记为正。 */
    val balanceSign: Long get() = ledgerType.balanceSign

    val isExpenseSide: Boolean get() = ledgerType == AccType.EXPENSE || ledgerType == AccType.INCOME
    val isBalanceSide: Boolean get() = ledgerType == AccType.ASSET || ledgerType == AccType.LIABILITY

    /**
     * 余额在当前报表上的性质。
     *
     * 一般资产 / 负债保持其静态性质；信用卡按余额方向派生：
     * 本库按信用方向记余额，正数 = 欠款（LIABILITY），负数 = 溢缴款（ASSET）。
     * 余额为零的信用卡仍归负债的正常方向，金额为零，不影响报表。
     */
    fun statementType(balanceMinor: Long): AccType? = when {
        !isBalanceSide -> null
        isCreditCard -> if (balanceMinor < 0L) AccType.ASSET else AccType.LIABILITY
        else -> ledgerType
    }

    /** 报表列示的正数金额：溢缴信用卡的负数余额转成资产金额，其他余额账户保持原值。 */
    fun statementAmount(balanceMinor: Long): Long = when {
        !isBalanceSide -> 0L
        isCreditCard -> if (balanceMinor < 0L) -balanceMinor else balanceMinor
        else -> balanceMinor
    }
}

/**
 * 某个月的预算进度（分）。首页 hero 与桌面小组件共用同一套口径：
 * - 按科目设过预算：额度 = 这些科目的额度之和，已用 = **只算这些科目**的支出
 *   （没设预算的科目花再多也不该算成超支）；
 * - 一个科目都没设：回落到旧的单一月度总额，已用 = 当月全部支出。
 */
data class BudgetMeter(
    val limitMinor: Long,
    val usedMinor: Long,
    /** 当月全部支出（分），用于小组件「本月支出」大字；与预算口径可能不同。 */
    val expenseMinor: Long
) {
    /** 没设额度不算超支；即使已用 > 0，也只是「未设预算」。 */
    val over: Boolean get() = limitMinor > 0L && usedMinor > limitMinor
    val remainingMinor: Long get() = kotlin.math.abs(limitMinor - usedMinor)
    /** 进度条比例，限幅在 0..1；额度未设（≤0）时为 0。 */
    val ratio: Float
        get() = if (limitMinor > 0L) (usedMinor.toFloat() / limitMinor.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * 预算口径的唯一计算入口。
 *
 * @param budgets 该月按科目设的预算；为空表示走旧的单一总额。
 * @param spend 该月各科目发生额（分）。
 * @param legacyBudgetMinor 旧设置里的单一月度预算（分）。
 */
fun budgetMeter(
    expenseMinor: Long,
    budgets: Map<Long, Long>,
    spend: Map<Long, Long>,
    legacyBudgetMinor: Long,
    /** 旧版单一总额预算用的「计入预算的支出」；不走预算的凭证已排除，默认回落到 expenseMinor。 */
    budgetExpenseMinor: Long = expenseMinor
): BudgetMeter {
    if (budgets.isEmpty()) {
        return BudgetMeter(legacyBudgetMinor.coerceAtLeast(0L), budgetExpenseMinor, expenseMinor)
    }
    val total = budgets.values.sum()
    val used = budgets.keys.sumOf { spend[it] ?: 0L }
    return BudgetMeter(total, used, expenseMinor)
}

data class Posting(
    val accountId: Long,
    /** **记账本位币**金额（分）。平衡校验与所有报表只认这个。 */
    val amountMinor: Long,
    val projectId: Long? = null,
    val merchantId: Long? = null,
    /**
     * **原币金额**（分）。本币腿时等于 [amountMinor]；外币腿时是真正花出去的那笔钱。
     *
     * 双金额的原因：`amountMinor` 是「折成本位币之后」的数，用来保持 Σ=0；
     * 而用户要看的是「我到底花了几美元」，所以原币金额必须单独留一份。
     */
    val origMinor: Long = amountMinor,
    /** 原币 ISO 代码；空串 = 与凭证的 baseCurrency 相同（纯本币凭证不用重复存）。 */
    val origCurrency: String = "",
    /** 原币 → 记账本位币 的汇率快照：1 原币 = rateMicro/1e6 记账本位币。 */
    val rateMicro: Long = MICRO
)

data class Entry(
    val id: Long,
    val date: String,
    val memo: String = "",
    /** 非空 = 这是一条红字冲销凭证，指向被冲销的凭证。 */
    val reversalOf: Long? = null,
    /** 折扣金额（分，0 = 没有）：只记录，不参与分录；金额栏用它显示原价。 */
    val discountMinor: Long = 0L,
    /** 折扣的备注（可选）：例如「满 100 减 10」。 */
    val discountNote: String = "",
    /** 非空 = 这是一条退款凭证，指向被退款的原凭证。 */
    val refundOf: Long? = null,
    /** 非空 = 这是一条手续费凭证（提现），指向那笔转账。 */
    val feeOf: Long? = null,
    /** 时刻 HH:mm（可空）；只有「记到分钟」的来源（如 Sprouts 导入）会带。 */
    val timeMin: String = "",
    /**
     * 这张凭证**记账时的本位币**（ISO）。`postings.amountMinor` 的单位就是它。
     *
     * 本位币可以切，但历史凭证不重算——所以必须逐笔记住「当时用的是哪个本位币」，
     * 报表再按当前汇率折算（R2 方案）。
     */
    val baseCurrency: String = BASE_DEFAULT,
    val updatedAt: Long = 0L,
    val postings: List<Posting> = emptyList(),
    /**
     * 可选属性「Not in budget」：仍是一笔正常支出（进收支 / 报表 / 统计），
     * 但不计入预算进度（Home 预算条 / 按科目预算 / 桌面小组件 / 预算卡）。v3.85 / schema 16。
     */
    val notInBudget: Boolean = false
) {
    fun total(): Long = postings.sumOf { it.amountMinor }

    fun day(): LocalDate = try {
        LocalDate.parse(date)
    } catch (e: Exception) {
        LocalDate.now()
    }

    fun month(): YearMonth = YearMonth.from(day())

    fun isReversal(): Boolean = reversalOf != null
}

/**
 * 维度：项目。分录上的 `projectId` 指向它，用于「同一笔钱属于哪个项目」的归类。
 * 维度不参与平衡校验，删掉也不影响凭证——所以不做红字，只归档。
 */
data class Project(
    val id: Long,
    val name: String,
    val archived: Boolean = false,
    val sortOrder: Int = 0
)

/** 维度：商户。币种/地址等字段等真正需要时再加，避免空列。 */
data class Merchant(
    val id: Long,
    val name: String,
    val archived: Boolean = false
)

/**
 * 维度筛选：只看某个项目（或某个商户）的凭证。
 * [label] 是给筛选 chip 显示的名字（已按语言解析好）。
 */
/**
 * 汇率精度：**1e6 = 1.0**。
 *
 * 用整数存汇率（而不是 Double/Math.round）：`amount_minor × rate / 1e6` 要能精确到分，
 * 浮点会在 6 位小数上漂，试算平衡立刻差 1 分钱。
 */
const val MICRO: Long = 1_000_000L

/**
 * 默认本位币。切本位币是后面的事，但从 v13 起数据结构就按「凭证自带本位币」存，
 * 切的时候不用再迁移一次。
 */
const val BASE_DEFAULT: String = "CNY"

/**
 * 快速筛选的「方向」：只看支出 / 只看收入。
 *
 * 转账、期初余额这类没有收支腿的凭证**两边都不算**（[kindOf] 返回 null），
 * 所以按哪个方向筛都不会把它们带出来——这是刻意的：它们是资金搬运，不是收支。
 */
enum class FlowKind { EXPENSE, INCOME }

/**
 * 一条筛选条件。三种来源共用同一个列表，语义一律是 **AND**：
 * - **维度**（项目 / 商户 / 标签）：挂在分录或凭证上，靠 [EntryDims] 匹配
 * - **备注关键词**（[note]，v3.87）：匹配备注 / 折扣备注 / 关联退款备注（[NoteSearch]）
 * - **SearchPage 结构化条件**（v3.89）：账户、科目、绝对日期 range、金额 range、类型
 * - **某一天**（[day]）：日历点格子进来的，当月的日号
 * - **方向**（[kind]）：顶部「支出 / 收入」点进来的
 *
 * 放在同一个列表里是为了只有一份筛选状态：chip 行、列表、统计、报表、流水页
 * 都读这一份，不会出现「这里筛了、那里没筛」。
 */
data class DimFilter(
    val isProject: Boolean,
    val id: Long,
    val label: String,
    /** true 表示按标签筛（此时 [isProject] 无意义）。 */
    val isTag: Boolean = false,
    /** 非空 = 只看**某一天**（值 = 当月日号 1..31）。 */
    val day: Int? = null,
    /** 非空 = 只看支出 / 只看收入。 */
    val kind: FlowKind? = null,
    /**
     * 非空 = 备注关键词筛选（v3.87）：匹配主备注 / 折扣备注 / 退款备注；
     * 空白分词 AND，支持引号短语。空串按 null 处理。
     */
    val note: String? = null,
    /** v3.89：按余额账户（资产 / 负债叶子）筛；命中任一 posting。 */
    val isAccount: Boolean = false,
    /** v3.89：按科目（损益叶子，含父级汇总）筛。 */
    val isCategory: Boolean = false,
    /** v3.89：绝对日期 range，ISO `YYYY-MM-DD`，两端都包含；可只给一边。 */
    val fromDate: String? = null,
    val toDate: String? = null,
    /** v3.89：金额 range（本位币分，含端点）；可只给一边。 */
    val amountMinMinor: Long? = null,
    val amountMaxMinor: Long? = null,
    /** v3.89：转账 / 期初的类型条件（expense / income 仍用 [kind]）。 */
    val entryKind: String? = null
) {
    /**
     * 真正的维度筛选。
     *
     * 日历的每日净额与顶部三个数字都**只认维度 / 内容筛选**（日历本来就按天分格，
     * 顶部数字由 [day] 决定），否则「只看支出」会把收入那格变成 0，数字自己打自己。
     * 关键词 / 账户 / 科目 / 日期 range / 金额 / 类型（转账、期初）都算可作用于日历的筛选。
     */
    val isDim: Boolean get() = day == null && kind == null
}

/**
 * 凭证的收支方向：有叶子支出腿 = 支出，有叶子收入腿 = 收入，都没有（转账 / 期初）= null。
 *
 * 退款凭证是「正数支出」，仍算支出；提现手续费挂在费用科目上，也算支出。
 */
fun kindOf(e: Entry, accounts: Map<Long, Account>): FlowKind? = when {
    e.postings.any { p -> accounts[p.accountId]?.let { it.leaf && it.type == AccType.EXPENSE } == true } ->
        FlowKind.EXPENSE
    e.postings.any { p -> accounts[p.accountId]?.let { it.leaf && it.type == AccType.INCOME } == true } ->
        FlowKind.INCOME
    else -> null
}

/** 一笔「可被退款的原始支出」：日期、商户、金额（分）。 */
data class RefundCandidate(
    val id: Long,
    val date: String,
    val merchantId: Long?,
    val amountMinor: Long
)

/** 一条待对接的退款（来自导入）：金额、日期、商户。 */
data class RefundRequest(
    val amountMinor: Long,
    val date: String,
    val merchantId: Long?
)

/**
 * 退款对接的匹配规则（纯逻辑，便于单测）：
 *
 * 在**同一商户**、金额不超过原支出、日期不晚于退款的候选里，取日期最近的一笔；
 * 每笔原支出只能用一次。商户为空的退款放宽为只按金额+日期匹配。
 * 返回 (退款下标 → 原支出)，未匹配的退款不出现在结果里。
 */
fun matchRefunds(
    requests: List<RefundRequest>,
    candidates: List<RefundCandidate>
): List<Pair<Int, RefundCandidate>> {
    val used = HashSet<Long>()
    val out = ArrayList<Pair<Int, RefundCandidate>>()
    for ((i, r) in requests.withIndex()) {
        var best: RefundCandidate? = null
        for (c in candidates) {
            if (c.id in used) continue
            if (r.merchantId != null && c.merchantId != r.merchantId) continue
            if (c.amountMinor < r.amountMinor) continue
            if (c.date > r.date) continue
            if (best == null || c.date > best.date) best = c
        }
        if (best != null) {
            used.add(best.id)
            out.add(i to best)
        }
    }
    return out
}

/**
 * 一条凭证身上出现过的维度（项目 / 商户）与标签，供筛选匹配用。
 * 抽成纯数据是为了让**多选 AND 语义**能被 JVM 单测覆盖（Store 依赖 Android SQLite）。
 */
data class EntryDims(
    val projectIds: Set<Long> = emptySet(),
    val merchantIds: Set<Long> = emptySet(),
    val tagIds: Set<Long> = emptySet()
)

/**
 * 维度筛选的匹配规则：**多选是 AND** —— 选中的每一条都必须命中。
 *
 * 同一维度内选两个值通常无意义（一个项目不可能同时等于两个 id），AND 的价值在跨维度：
 * 「项目 X 且 商户 Y 且 标签 Z」。空列表表示不筛选。
 */
fun matchesFilters(
    filters: List<DimFilter>,
    dims: EntryDims,
    /** 凭证所在月的日号（1..31）；只有列表里带 [DimFilter.day] 时才用得上。 */
    dayOfMonth: Int? = null,
    /** 凭证的方向；转账 / 期初为 null。只有带 [DimFilter.kind] 时才用得上。 */
    kind: FlowKind? = null,
    /**
     * 这条凭证的全部备注字段（主备注 / 折扣备注 / 关联退款备注）；
     * 只有 filters 里带 [DimFilter.note] 时才用得上。空 = 不命中任何备注条件。
     */
    noteFields: List<String> = emptyList(),
    /** 凭证日期 ISO（`YYYY-MM-DD`）；只在带日期 range 时用。 */
    date: String? = null,
    /** 凭证所有 posting 的 accountId；只在带账户条件时用。 */
    accountIds: Set<Long> = emptySet(),
    /** 损益腿 accountId + top-level 父科目 id；只在带科目条件时用。 */
    categoryIds: Set<Long> = emptySet(),
    /** 搜索金额（本位币分，见 [SearchFacts.amountMinor]）；只在带金额条件时用。 */
    amountMinor: Long? = null,
    /** 凭证类型（[SearchFacts.entryKind]）；只在带 [DimFilter.entryKind] 时用。 */
    entryKind: String? = null
): Boolean = filters.all { f ->
    when {
        f.day != null -> f.day == dayOfMonth
        f.kind != null -> f.kind == kind
        f.note != null -> NoteSearch.matches(noteFields, f.note)
        f.fromDate != null || f.toDate != null ->
            date != null &&
                (f.fromDate == null || date >= f.fromDate) &&
                (f.toDate == null || date <= f.toDate)
        f.amountMinMinor != null || f.amountMaxMinor != null ->
            amountMinor != null &&
                (f.amountMinMinor == null || amountMinor >= f.amountMinMinor) &&
                (f.amountMaxMinor == null || amountMinor <= f.amountMaxMinor)
        f.entryKind != null -> f.entryKind == entryKind
        f.isAccount -> f.id in accountIds
        f.isCategory -> f.id in categoryIds
        f.isTag -> f.id in dims.tagIds
        f.isProject -> f.id in dims.projectIds
        else -> f.id in dims.merchantIds
    }
}

/** 标签：挂在整张凭证上（键是 entry_id + tag_id），跨设备稳定。 */
data class Tag(val id: Long = 0L, val name: String)

/** 某科目某月的预算（分）。 */
data class Budget(
    val accountId: Long,
    val month: String,
    val amountMinor: Long
)

/**
 * 周期/分期规则（v1 只做「每月同一日」）：
 *   [totalCount] = 0 表示永久，> 0 表示分期，记满就自动停。
 *   [nextDate] 是下一次该记的日期（YYYY-MM-DD），补记时按它逐次推进。
 */
data class RecurringRule(
    val id: Long = 0L,
    val name: String,
    val categoryId: Long,
    val accountId: Long,
    val amountMinor: Long,
    val memo: String = "",
    /** monthly / weekly / yearly */
    val freq: String = "monthly",
    /** monthly：每月几号；yearly：几号。29–31 在小月自动夹到月末。 */
    val dayOfMonth: Int = 1,
    /** yearly：几月（1–12）。 */
    val monthOfYear: Int = 1,
    /** weekly：星期几（1=周一 … 7=周日）。 */
    val weekday: Int = 1,
    val totalCount: Int = 0,
    val doneCount: Int = 0,
    val nextDate: String,
    val active: Boolean = true,
    /** 同步合并用：同一 id 取 updatedAt 较新的那份。 */
    val updatedAt: Long = 0L
)

/**
 * 周期记账的纯逻辑：什么时候该记、记完怎么推进。
 * 不碰数据库，`tools/LedgerTest.kt` 直接跑断言。
 */
object Recurring {

    const val MONTHLY = "monthly"
    const val WEEKLY = "weekly"
    const val YEARLY = "yearly"
    /** 每两周（14 天）。 */
    const val BIWEEKLY = "biweekly"
    /** 按工作日：周一至周五，跳过周六周日。 */
    const val WEEKDAY = "weekday"

    private fun clampDay(d: LocalDate, day: Int): LocalDate =
        d.withDayOfMonth(day.coerceIn(1, d.lengthOfMonth()))

    private fun yearlyDate(year: Int, month: Int, day: Int): LocalDate {
        val m = month.coerceIn(1, 12)
        return LocalDate.of(year, m, 1).let { it.withDayOfMonth(day.coerceIn(1, it.lengthOfMonth())) }
    }

    /** 不早于 d 的第一个工作日（周一至周五）。 */
    fun nextWeekday(d: LocalDate): LocalDate = nextWorkday(d)

    /**
     * 从 d 开始（含）往后找第一个工作日：跳过周末与法定节假日，
     * 但调休上班日（周末却要上班）算工作日。判定在 [Holidays] 里，纯逻辑可测。
     */
    private fun nextWorkday(d: LocalDate): LocalDate = Holidays.nextWorkday(d)

    /** 从 [startsOn] 起第一个不早于它的「每月 day 号」。 */
    fun firstDue(startsOn: LocalDate, day: Int): LocalDate = firstDue(startsOn, MONTHLY, day, 1, 1)

    /**
     * 按频率算第一个到期日：
     * - monthly：每月 [day] 号（小月夹到月末）
     * - weekly：最近的一个星期 [weekday]（1=周一 … 7=周日）
     * - yearly：[monthOfYear] 月 [day] 号，今年过了就明年
     */
    fun firstDue(
        startsOn: LocalDate,
        freq: String,
        day: Int,
        monthOfYear: Int = 1,
        weekday: Int = 1
    ): LocalDate = when (freq) {
        WEEKLY -> startsOn.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(weekday.coerceIn(1, 7))))
        BIWEEKLY -> startsOn.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(weekday.coerceIn(1, 7))))
        WEEKDAY -> nextWeekday(startsOn)
        YEARLY -> {
            val thisYear = yearlyDate(startsOn.year, monthOfYear, day)
            if (thisYear.isBefore(startsOn)) yearlyDate(startsOn.year + 1, monthOfYear, day) else thisYear
        }
        else -> {
            val thisMonth = clampDay(startsOn, day)
            if (thisMonth.isBefore(startsOn)) clampDay(startsOn.plusMonths(1), day) else thisMonth
        }
    }

    /** 下一条该记的日期；返回 null 表示这条规则已经记完/停用。 */
    fun nextDue(rule: RecurringRule): LocalDate? {
        if (!rule.active) return null
        if (rule.totalCount > 0 && rule.doneCount >= rule.totalCount) return null
        return try {
            LocalDate.parse(rule.nextDate)
        } catch (e: Exception) {
            null
        }
    }

    /** 记完一次之后的下一条规则（doneCount + 1、nextDate 按频率推进）。 */
    fun advance(rule: RecurringRule): RecurringRule {
        val due = nextDue(rule) ?: return rule
        val done = rule.doneCount + 1
        val finished = rule.totalCount > 0 && done >= rule.totalCount
        val next = when (rule.freq) {
            WEEKLY -> due.plusWeeks(1)
            BIWEEKLY -> nextWorkday(due.plusWeeks(2))
            WEEKDAY -> nextWorkday(due.plusDays(1))
            YEARLY -> yearlyDate(due.year + 1, rule.monthOfYear, rule.dayOfMonth)
            else -> clampDay(due.plusMonths(1), rule.dayOfMonth)
        }
        return rule.copy(doneCount = done, nextDate = next.toString(), active = !finished)
    }

    /** 把规则推进到「下次还没到期」的状态（补记之后落库用）。 */
    fun finalState(rule: RecurringRule, today: LocalDate): RecurringRule {
        var r = rule
        var guard = 0
        while (guard++ < 240) {
            val due = nextDue(r) ?: break
            if (due.isAfter(today)) break
            r = advance(r)
        }
        return r
    }

    /**
     * 今天（含）之前所有该补的账：[凭证] 按到期日生成，不是按今天——
     * 补记晚开几天也不会把账算错月份。
     */
    fun dueEntries(
        today: LocalDate,
        rules: List<RecurringRule>,
        accounts: Map<Long, Account>,
        baseCurrency: String = BASE_DEFAULT,
        /** 1 外币 = rateMicro/1e6 当前本位币；缺汇率返回 0（该规则这轮不记，也不推进）。 */
        rateOf: (String) -> Long = { 0L }
    ): List<Pair<RecurringRule, Entry>> {
        val out = ArrayList<Pair<RecurringRule, Entry>>()
        for (rule in rules) {
            var r = rule
            var guard = 0
            while (guard++ < 240) {          // 上限：20 年，防死循环
                val due = nextDue(r) ?: break
                if (due.isAfter(today)) break
                val cat = accounts[rule.categoryId] ?: break
                val acc = accounts[rule.accountId] ?: break
                // v3.85：规则的 amountMinor 始终按**账户币种**记；外币账户按当前汇率折成本位币。
                // 之前一律用 Ledger.expense(amountMinor) → 美元账户被扣了人民币数字，
                // 且没有原币 / 汇率快照。缺汇率就不记（不推进），等汇率补上再补记。
                val cur = acc.currency.trim().uppercase().ifEmpty { baseCurrency }
                val foreign = !cur.equals(baseCurrency, ignoreCase = true)
                val rate = if (foreign) rateOf(cur) else MICRO
                if (foreign && rate <= 0L) break
                val entry = if (cat.type == AccType.INCOME) {
                    if (foreign) Ledger.incomeFx(
                        due.toString(), rule.amountMinor, cur, rate, rule.categoryId, rule.accountId, rule.memo,
                        accountType = acc.ledgerType
                    ) else Ledger.income(
                        due.toString(), rule.amountMinor, rule.categoryId, rule.accountId, rule.memo,
                        accountType = acc.ledgerType
                    )
                } else {
                    if (foreign) Ledger.expenseFx(
                        due.toString(), rule.amountMinor, cur, rate, rule.categoryId, rule.accountId, rule.memo,
                        accountType = acc.ledgerType
                    ) else Ledger.expense(
                        due.toString(), rule.amountMinor, rule.categoryId, rule.accountId, rule.memo,
                        accountType = acc.ledgerType
                    )
                }
                out.add(r to entry)
                r = advance(r)
            }
        }
        return out
    }
}

/** 校验结果：null 表示通过。 */
object Ledger {

    /**
     * 存储版本：
     *   2 → 复式记账（凭证 + 分录 + 账户）
     *   3 → 维度表（projects / merchants / tags / posting_tags）
     *   4 → 按科目预算（budgets）
     *   5 → 周期/分期规则（recurring_rules）
     *   6 → 周期规则支持每周 / 每年（freq / month_of_year / weekday）
     *   7 → 凭证级标签（entry_tags）
     *   8 → 折扣（只记录）与退款关联（entries.discount_minor / refund_of）
     *   9 → 提现手续费关联（entries.fee_of）
     *  10 → 账户渠道属性（accounts.channel）
     *  11 → 记录时刻（entries.time_min，HH:mm）
     *  12 → 折扣备注（entries.discount_note）
     *  13 → 多币种地基（accounts.currency / entries.base_currency / postings 原币字段 / rates）
     *  14 → 汇率历史（rate_history）
     *  15 → 账户分组（accounts.group_key）
     *  16 → 每笔凭证的 Not in budget 属性（entries.not_in_budget）
     *  17 → 稳定 UID / 导入幂等
     *  18 → 信用卡固定信用方向：把 Credit card 组的 ASSET 型历史账户迁到 LIABILITY 方向
     *
     * 同步快照里 `schema` 写成这个值；JSON 恢复 / 同步只接受 [MIN_COMPAT]..SCHEMA。
     * schema 18 改了信用卡余额方向，旧 JSON 快照必须先明确迁移；本轮不做旧格式兼容，
     * 因此 [MIN_COMPAT] 与当前 SCHEMA 相同，旧包会被拒绝而不是按新方向误读。
     */
const val SCHEMA = 18
    const val MIN_COMPAT = 18

    fun validate(e: Entry, accounts: Map<Long, Account>): String? {
        if (e.postings.size < 2) return "postings<2"
        if (e.postings.any { it.amountMinor == 0L }) return "zero-amount"
        if (!balanced(e, accounts)) return "unbalanced"
        if (e.date.isEmpty()) return "no-date"
        try {
            LocalDate.parse(e.date)
        } catch (ex: Exception) {
            return "bad-date"
        }
        for (p in e.postings) {
            val a = accounts[p.accountId] ?: return "missing-account"
            if (a.isGroup) return "group-account"
        }
        return null
    }

    /** 借贷平衡：按账户类型的正常方向带符号后求和为 0。 */
    fun balanced(e: Entry, accounts: Map<Long, Account>): Boolean =
        e.postings.sumOf { p ->
            val a = accounts[p.accountId] ?: return@sumOf Long.MAX_VALUE / 4
            a.balanceSign * p.amountMinor
        } == 0L

    /** 支出：借 科目 / 贷 账户。维度挂在科目那条腿上（它才是「这笔钱花在哪」）。 */
    /**
     * 退款：把原凭证的金额按 [amountMinor] 原路退回。
     *
     * 分录是原支出/收入的镜像——支出科目冲减、付款账户加回（收入则相反），
     * 所以净资产与科目支出都会如实减少；`refundOf` 指向原凭证，用于列表里显示关联。
     */
    fun refund(
        original: Entry,
        amountMinor: Long,
        accountId: Long,
        categoryId: Long,
        date: String,
        income: Boolean,
        memo: String = "",
        /** 退款原路退回的账户类型；负债型信用卡的资产方向与资产账户相反。 */
        accountType: AccType = AccType.ASSET
    ): Entry = Entry(
        0, date, memo,
        refundOf = original.id,
        notInBudget = original.notInBudget,
        postings = listOf(
            // 退款是原分录的镜像：支出退款冲减费用；账户腿沿该账户的反方向退回。
            // 资产账户：支出退款 +a、收入退款 −a；负债型信用卡的符号相反。
            Posting(categoryId, -amountMinor),
            Posting(accountId, (if (income) -amountMinor else amountMinor) * accountType.balanceSign)
        )
    )

    /**
     * 提现手续费：默认费率与下限按**转出账户**区分（微信 0.1% 最低 ¥0.01，支付宝 0.1% 最低 ¥0.10）。
     * 只对「微信 / 支付宝 → 银行卡」这一种组合生效，别的转账不给这个字段。
     */
    const val CH_WECHAT = "wechat"
    const val CH_ALIPAY = "alipay"
    const val CH_BANK = "bank"

    /**
     * 提现手续费：按账户的**渠道属性**判定（不再看账户名，改名不影响）。
     * 微信 0.1% 最低 ¥0.01，支付宝 0.1% 最低 ¥0.10；只有「微信/支付宝 → 银行卡」才有。
     */
    fun withdrawalFee(from: Account, to: Account, amountMinor: Long): Long {
        if (to.channel != CH_BANK) return 0L
        val min = when (from.channel) {
            CH_WECHAT -> 1L                  // ¥0.01
            CH_ALIPAY -> 10L                 // ¥0.10
            else -> return 0L                // 现金/银行卡等不产生提现手续费
        }
        return maxOf(Math.round(amountMinor * 0.001), min)
    }

    /** 手续费凭证：借「手续费」科目 / 贷转出账户。 */
    fun fee(
        original: Entry,
        amountMinor: Long,
        feeCategoryId: Long,
        payAccountId: Long,
        date: String,
        memo: String = "",
        /** 手续费从哪个类型的账户扣；信用卡手续费增加欠款，不按资产账户处理。 */
        payAccountType: AccType = AccType.ASSET
    ): Entry = Entry(
        0, date, memo,
        feeOf = original.id,
        postings = listOf(
            Posting(feeCategoryId, amountMinor),
            Posting(payAccountId, -amountMinor * payAccountType.balanceSign)
        )
    )
    fun expense(
        date: String,
        amountMinor: Long,
        categoryId: Long,
        accountId: Long,
        memo: String = "",
        projectId: Long? = null,
        merchantId: Long? = null,
        /**
         * 付款账户的**正常记账方向**。默认 ASSET 保持普通付款调用简洁；
         * 负债型信用卡必须传 LIABILITY：刷卡增加欠款（信用方向为正），不是赊账式还款。
         */
        accountType: AccType = AccType.ASSET
    ): Entry = Entry(0, date, memo, postings = listOf(
        Posting(categoryId, amountMinor, projectId, merchantId),
        Posting(accountId, -amountMinor * accountType.balanceSign)
    ))

    /** 收入：借 账户 / 贷 科目。 */
    fun income(
        date: String,
        amountMinor: Long,
        categoryId: Long,
        accountId: Long,
        memo: String = "",
        projectId: Long? = null,
        merchantId: Long? = null,
        /** 收款账户的正常记账方向；信用卡入账会减少欠款 / 增加溢缴。 */
        accountType: AccType = AccType.ASSET
    ): Entry = Entry(0, date, memo, postings = listOf(
        Posting(accountId, amountMinor * accountType.balanceSign),
        Posting(categoryId, amountMinor, projectId, merchantId)   // 收入 +（贷，该账户的贷方为正）
    ))

    /**
     * 转账：金额从 `from` 转到 `to`，借 to / 贷 from。
     *
     * 两条腿都按**各自账户的正常方向**带符号（资产借正、负债贷正），也就是
     * 「转入 = 借记 to」「转出 = 贷记 from」：
     *
     *   资产 → 资产：+amount / −amount
     *   资产 → 负债（还款）：−amount / −amount   负债减少
     *   负债 → 资产（借入）：+amount / +amount   负债增加
     *
     * 三种都满足 Σ sign(type)·amount = 0，且净资产不变。早期只做 `to + / from −`，
     * 跨类型（资产→负债）会算成不平衡而被静默丢弃。
     */
    fun transfer(
        date: String,
        amountMinor: Long,
        from: Account,
        to: Account,
        memo: String = ""
    ): Entry = Entry(0, date, memo, postings = listOf(
        Posting(to.id, amountMinor * to.balanceSign),
        Posting(from.id, -amountMinor * from.balanceSign)
    ))

    /** 原币 → 记账本位币，四舍五入到分（HALF_UP）。 */
    /** 本位币金额 → 原币（「转入外币账户」时用，是 [baseOf] 的反算）。 */
    fun origOf(baseMinor: Long, rateMicro: Long): Long =
        if (rateMicro <= 0L) {
            0L
        } else {
            java.math.BigDecimal.valueOf(baseMinor)
                .multiply(java.math.BigDecimal.valueOf(MICRO))
                .divide(java.math.BigDecimal.valueOf(rateMicro), 0, java.math.RoundingMode.HALF_UP)
                .toLong()
        }

    fun baseOf(origMinor: Long, rateMicro: Long): Long =
        java.math.BigDecimal.valueOf(origMinor)
            .multiply(java.math.BigDecimal.valueOf(rateMicro))
            .divide(java.math.BigDecimal.valueOf(MICRO), 0, java.math.RoundingMode.HALF_UP)
            .toLong()

    /**
     * 外币支出：金额按**原币**给（用户手里就是 `-$14.90`），本位币由汇率折算。
     *
     * - 科目腿：本位币金额（报表口径）
     * - 账户腿：`amountMinor` 是本位币（保持 Σ=0），`origMinor/origCurrency/rateMicro` 才是原币
     *
     * 两条腿用同一个折算结果的正负，所以不会出现「差一分钱」的平衡问题——
     * 需要吸收差额的是多腿凭证（本库的支出/收入最多两腿）。
     */
    fun expenseFx(
        date: String,
        origMinor: Long,
        currency: String,
        rateMicro: Long,
        categoryId: Long,
        accountId: Long,
        memo: String = "",
        projectId: Long? = null,
        merchantId: Long? = null,
        accountType: AccType = AccType.ASSET
    ): Entry {
        val base = baseOf(origMinor, rateMicro)
        return Entry(0, date, memo, postings = listOf(
            Posting(categoryId, base, projectId, merchantId),
            Posting(
                accountId, -base * accountType.balanceSign,
                origMinor = -origMinor * accountType.balanceSign,
                origCurrency = currency, rateMicro = rateMicro
            )
        ))
    }

    /** 外币收入：借 账户（原币）/ 贷 科目（本位币）。 */
    fun incomeFx(
        date: String,
        origMinor: Long,
        currency: String,
        rateMicro: Long,
        categoryId: Long,
        accountId: Long,
        memo: String = "",
        projectId: Long? = null,
        merchantId: Long? = null,
        accountType: AccType = AccType.ASSET
    ): Entry {
        val base = baseOf(origMinor, rateMicro)
        // 资产型收款账户沿借方正方向；信用卡入账在信用方向的反方向（减少欠款）。
        return Entry(0, date, memo, postings = listOf(
            Posting(
                accountId, base * accountType.balanceSign,
                origMinor = origMinor * accountType.balanceSign,
                origCurrency = currency, rateMicro = rateMicro
            ),
            Posting(categoryId, base, projectId, merchantId)
        ))
    }

    /**
     * 跨币种转账：转出账户按**原币**，转入账户按折算后的本位币。
     * 一个汇率就够——两腿本来就应该差这个汇率。
     */
    fun transferFx(
        date: String,
        origMinor: Long,
        currency: String,
        rateMicro: Long,
        from: Account,
        to: Account,
        memo: String = "",
        /** true = 输入的金额是**转出账户**的币种（外币 → 本位币）；false = 输入的是本位币、转入账户是外币。 */
        origIsFrom: Boolean = true
    ): Entry {
        if (!origIsFrom) {
            // 本位币转出、外币转入：本位币金额已知，反算转入账户的原币
            val toOrig = origOf(origMinor, rateMicro)
            return Entry(0, date, memo, postings = listOf(
                Posting(
                    to.id,
                    origMinor * to.balanceSign,
                    origMinor = toOrig * to.balanceSign,
                    origCurrency = currency,
                    rateMicro = rateMicro
                ),
                Posting(from.id, -origMinor * from.balanceSign)
            ))
        }
        val base = baseOf(origMinor, rateMicro)
        return Entry(0, date, memo, postings = listOf(
            Posting(to.id, base * to.balanceSign),
            Posting(
                from.id,
                -base * from.balanceSign,
                origMinor = -origMinor * from.balanceSign,
                origCurrency = currency,
                rateMicro = rateMicro
            )
        ))
    }

    /**
     * 期初余额：把某账户余额建立（或调整）到目标值，差额进「期初权益」。
     *
     *   资产：借 账户 / 贷 权益  → 账户余额 +delta，净资产 +delta
     *   负债：贷 负债 / 借 权益  → 负债余额 +delta，净资产 −delta
     *
     * 两种都满足平衡校验 Σ sign(type)·amount = 0。
     */
    fun opening(
        date: String,
        accountId: Long,
        type: AccType,
        deltaMinor: Long,
        equityId: Long,
        memo: String = ""
    ): Entry? {
        if (deltaMinor == 0L) return null
        val equityLeg =
            if (type == AccType.LIABILITY || type == AccType.EQUITY) -deltaMinor else deltaMinor
        return Entry(
            0, date, memo,
            postings = listOf(Posting(accountId, deltaMinor), Posting(equityId, equityLeg))
        )
    }

    /**
     * 同步冲突：同一条记录两边内容不同，且**双方都在上次同步之后改过**。
     *
     * 只有一方改过不算冲突（那是正常同步）；两边都改、且最终内容不同，才是需要提示的覆盖。
     */
    fun isConflict(local: Entry, remote: Entry, lastSyncAt: Long): Boolean {
        if (local.id != remote.id) return false
        if (!differs(local, remote)) return false
        return local.updatedAt > lastSyncAt && remote.updatedAt > lastSyncAt
    }

    /** 内容是否不同（忽略 id 与 updatedAt）。 */
    /**
     * 两条凭证内容是否不同（导入预览用它判断「重复导入有没有变化」）。
     *
     * 分录**按内容比，不比顺序**：CSV 一行只带一个账户，回导时科目腿一定排在最前，
     * 而库里有些凭证（两条腿都是收入/支出科目的）原本第一腿是另一条。
     * 顺序不影响平衡、报表、筛选任何一件事，拿它判「变了」只会让重复导入每次报更新。
     */
    fun differs(a: Entry, b: Entry): Boolean {
        if (a.date != b.date || a.memo != b.memo ||
            a.discountMinor != b.discountMinor || a.timeMin != b.timeMin ||
            a.notInBudget != b.notInBudget
        ) return true
        fun sorted(e: Entry): List<Posting> = e.postings.sortedWith(
            compareBy({ it.accountId }, { it.amountMinor }, { it.origMinor }, { it.origCurrency })
        )
        return sorted(a) != sorted(b)
    }
    /**
     * 红字冲销：金额全部取反，reversalOf 指向原件。
     *
     * 日期沿用**原件**的日期，不用今天：删除对用户意味着「这条不存在」，
     * 所以冲销必须落在原件所在的月份里，把该月合计抵消回 0。若按今天记账，
     * 删掉上个月的支出会让上个月仍算这笔钱、本月金额却莫名减少。
     */
    fun reversal(
        original: Entry,
        newId: Long,
        now: Long,
        /** 冲销备注的前缀，由调用方按当前语言传入（模型层不认识文案）。 */
        prefix: String = ""
    ): Entry = Entry(
        id = newId,
        date = original.date,
        memo = if (original.memo.isEmpty()) "" else prefix + original.memo,
        reversalOf = original.id,
        updatedAt = now,
        postings = original.postings.map { it.copy(amountMinor = -it.amountMinor) }
    )

    /**
     * 账户余额（仅叶子节点）。符号沿用约定：
     * 资产为正 = 有钱，负债为正 = 欠钱，费用/收入为当期发生额。
     */
    fun balances(entries: List<Entry>): Map<Long, Long> {
        val out = HashMap<Long, Long>()
        for (e in entries) {
            for (p in e.postings) {
                out[p.accountId] = (out[p.accountId] ?: 0L) + p.amountMinor
            }
        }
        return out
    }

    /** 净资产 = Σ资产 − Σ负债（只算叶子）。 */
    /**
     * 把 [amountMinor]（单位是 [from]）折算成 [to]。
     *
     * [rates]：1 单位某币 = rate/1e6 单位**当前本位币**（当前本位币自己那一项是 [MICRO]）。
     * 只要涉及的两个币种都在表里，任意两币之间都能交叉算。
     *
     * **缺汇率返回 null**，调用方必须显式处理（报表页报「N 笔缺汇率，未计入」）。
     * 绝不能静默按 1.0 兜底——那等于把美元当人民币进报表，而且看不出错。
     */
    fun convert(amountMinor: Long, from: String, to: String, rates: Map<String, Long>): Long? {
        if (from == to) return amountMinor
        val rf = rates[from] ?: return null
        val rt = rates[to] ?: return null
        if (rt <= 0L) return null
        return java.math.BigDecimal.valueOf(amountMinor)
            .multiply(java.math.BigDecimal.valueOf(rf))
            .divide(java.math.BigDecimal.valueOf(rt), 0, java.math.RoundingMode.HALF_UP)
            .toLong()
    }

    /**
     * **重标历史**：把某账户的历史分录改成新币种。
     *
     * 前提：这个账户以前的金额其实是**原币数字**（当时 App 不认识币种，一律按本位币记）。
     * 所以做法是：账户腿的原币 = 折算前的金额、原币币种 = 新币种、汇率 = 快照；
     * 同时**整张凭证的所有腿等比缩放**（否则凭证就不平了）。
     *
     * 舍入：逐腿折算后把差额补到**最后一条腿**，保证 Σ sign·amount 严格为 0。
     * 这是一次**改账**：报表数字会变。
     */
    fun relabelEntry(
        e: Entry,
        accounts: Map<Long, Account>,
        accountId: Long,
        currency: String,
        rateMicro: Long
    ): Entry {
        if (rateMicro <= 0L) return e
        if (e.postings.none { it.accountId == accountId }) return e
        val legs = e.postings.mapIndexed { i, p ->
            val scaled = baseOf(p.amountMinor, rateMicro)
            if (p.accountId != accountId && p.origCurrency.isNotEmpty()) {
                // 另一条腿本身也是外币：只缩放本位币金额，它自己的原币/汇率不动
                p.copy(amountMinor = scaled)
            } else {
                p.copy(amountMinor = scaled, origMinor = scaled, origCurrency = "")
            }
        }.toMutableList()

        fun signOf(p: Posting): Long = accounts[p.accountId]?.balanceSign ?: 1L
        val resid = legs.sumOf { signOf(it) * it.amountMinor }
        if (resid != 0L && legs.isNotEmpty()) {
            val i = legs.lastIndex
            val s = signOf(legs[i])
            legs[i] = legs[i].copy(
                amountMinor = legs[i].amountMinor - resid * s,
                origMinor = legs[i].origMinor - resid * s
            )
        }
        val out = legs.map { p ->
            if (p.accountId != accountId) {
                p
            } else {
                // 原币 = 折算前的数字（用户当时敲的就是它），由最终金额反算以免差 1 分
                p.copy(origMinor = origOf(p.amountMinor, rateMicro), origCurrency = currency, rateMicro = rateMicro)
            }
        }
        return e.copy(postings = out)
    }

    /** 各账户的原币余额（Σ origMinor）；本币账户与 [balances] 相同。 */
    fun balancesOrig(entries: List<Entry>): Map<Long, Long> {
        val out = HashMap<Long, Long>()
        for (e in entries) {
            for (p in e.postings) {
                out[p.accountId] = (out[p.accountId] ?: 0L) + p.origMinor
            }
        }
        return out
    }

    /**
     * 报表口径的资产 / 负债合计。
     *
     * 和原始余额不同：信用卡是信用方向记账，因此需要逐账户按余额方向分类。
     *   - 欠款（正数）→ 负债
     *   - 溢缴（负数）→ 资产，按绝对值列示
     * 不能先把多张信用卡相加再判断正负。
     */
    data class StatementTotals(val assets: Long, val liabilities: Long)

    fun statementTotals(
        accounts: Collection<Account>,
        balances: Map<Long, Long>
    ): StatementTotals {
        var assets = 0L
        var liabilities = 0L
        for (a in accounts) {
            if (!a.leaf) continue
            val value = balances[a.id] ?: 0L
            when (a.statementType(value)) {
                AccType.ASSET -> assets += a.statementAmount(value)
                AccType.LIABILITY -> liabilities += a.statementAmount(value)
                else -> Unit
            }
        }
        return StatementTotals(assets, liabilities)
    }

    fun netAssets(accounts: Collection<Account>, entries: List<Entry>): Long {
        val total = statementTotals(accounts, balances(entries))
        return total.assets - total.liabilities
    }

    /** 一批凭证在某类账户上的发生额合计（分）。月份/维度筛选后的「合计」都用它。 */
    fun flowTotal(accounts: Collection<Account>, entries: List<Entry>, type: AccType): Long {
        val ids = accounts.filter { it.leaf && it.type == type }.map { it.id }.toSet()
        return entries.sumOf { e -> e.postings.filter { it.accountId in ids }.sumOf { it.amountMinor } }
    }

    /** 某类账户的全期合计（迁移自检用）。 */
    fun monthTotalAll(accounts: Collection<Account>, entries: List<Entry>, type: AccType): Long {
        val ids = accounts.filter { it.type == type && it.leaf }.map { it.id }.toSet()
        return entries.sumOf { e ->
            e.postings.filter { it.accountId in ids }.sumOf { it.amountMinor }
        }
    }

    /**
     * 某类账户在报表口径下的余额合计（分，只算叶子）。
     * ASSET / LIABILITY 按 [Account.statementType] 分类；其余类型按原类型汇总。
     */
    fun typeTotal(accounts: Collection<Account>, balances: Map<Long, Long>, type: AccType): Long =
        accounts.sumOf { a ->
            if (!a.leaf) return@sumOf 0L
            val value = balances[a.id] ?: 0L
            if (type == AccType.ASSET || type == AccType.LIABILITY) {
                if (a.statementType(value) == type) a.statementAmount(value) else 0L
            } else {
                if (a.type == type) value else 0L
            }
        }

    /**
     * 试算平衡：全部凭证的借方合计与贷方合计（分）。
     *
     * 分录金额是「该账户正常方向上的增量」，所以借记为正的账户（资产/费用）正数进借方、
     * 负数进贷方；贷记为正的账户（负债/权益/收入）反过来。每条凭证都平衡时两者必然相等。
     */
    fun trialBalance(accounts: Collection<Account>, entries: List<Entry>): Pair<Long, Long> {
        val byId = accounts.associateBy { it.id }
        var debit = 0L
        var credit = 0L
        for (e in entries) {
            for (p in e.postings) {
                val a = byId[p.accountId] ?: continue
                val signed = if (a.ledgerType.debitPositive) p.amountMinor else -p.amountMinor
                if (signed >= 0L) debit += signed else credit -= signed
            }
        }
        return debit to credit
    }

    /** 某类账户在某月的发生额（费用为正、收入为正，取绝对值方向由 type 决定）。 */
    fun monthTotal(accounts: Collection<Account>, entries: List<Entry>, ym: YearMonth, type: AccType): Long {
        val ids = accounts.filter { it.type == type && it.leaf }.map { it.id }.toSet()
        var sum = 0L
        for (e in entries) {
            if (e.month() != ym) continue
            for (p in e.postings) {
                if (p.accountId in ids) sum += p.amountMinor
            }
        }
        return sum
    }

    /** 把「凭证集合」折叠成列表视图：被冲销的原件与其红字凭证都不单独显示。 */
    fun visible(entries: List<Entry>): List<Entry> {
        val reversedIds = entries.filter { it.reversalOf != null }.mapNotNull { it.reversalOf }.toSet()
        return entries.filter { it.reversalOf == null && it.id !in reversedIds }
    }
}
