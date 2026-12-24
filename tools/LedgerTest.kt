package com.kiokunominamo.ledger

import com.kiokunominamo.design.*

/**
 * 纯逻辑断言：不依赖 Android，由 `tools/test_ledger.ps1` 用 kotlinc 编译后执行。
 * 覆盖符号约定、平衡、反冲、净资产、月度口径——账务重构必须有这一层。
 */
private var passed = 0
private var failed = 0

private fun ok(name: String, cond: Boolean, detail: String = "") {
    if (cond) {
        passed++
        println("  PASS  $name")
    } else {
        failed++
        println("  FAIL  $name  $detail")
    }
}

private fun accounts(): Map<Long, Account> = listOf(
    Account(1, "现金", AccType.ASSET),
    Account(2, "银行卡", AccType.ASSET),
    Account(3, "信用卡", AccType.LIABILITY, groupKey = "credit"),
    Account(4, "餐饮", AccType.EXPENSE, legacyKey = "food"),
    Account(5, "工资", AccType.INCOME, legacyKey = "salary"),
    Account(6, "期初余额", AccType.EQUITY),
    Account(7, "支出", AccType.EXPENSE, isGroup = true)
).associateBy { it.id }

fun main() {
    val acc = accounts()

    println("ledger tests")

    val exp = Ledger.expense("2026-11-21", 1490, 4, 1, "午饭")
    ok("expense balances", Ledger.balanced(exp, acc), exp.postings.toString())
    ok("expense valid", Ledger.validate(exp, acc) == null)

    val inc = Ledger.income("2026-11-20", 120000, 5, 2, "工资")
    ok("income balances", Ledger.balanced(inc, acc), inc.postings.toString())
    ok(
        "income leg is positive",
        inc.postings.first { it.accountId == 5L }.amountMinor == 120000L
    )

    // 维度（项目/商户）挂在科目腿上，不参与平衡
    val dimmed = Ledger.expense("2026-11-22", 2400, 4, 1, "装修", projectId = 10L, merchantId = 20L)
    ok("dimensioned expense balances", Ledger.balanced(dimmed, acc))
    val catLeg = dimmed.postings.first { it.accountId == 4L }
    ok("dims live on the category leg", catLeg.projectId == 10L && catLeg.merchantId == 20L,
        catLeg.toString())
    ok(
        "account leg carries no dims",
        dimmed.postings.first { it.accountId == 1L }.projectId == null
    )

    val transfer = Ledger.transfer("2026-11-20", 50000, acc[2]!!, acc[1]!!, "取现")
    ok("transfer balances", Ledger.balanced(transfer, acc))
    ok("transfer keeps net assets", Ledger.netAssets(acc.values, listOf(transfer)) == 0L)

    // 跨类型：资产 → 负债（还款），两条腿都减，净资产不变
    val repay = Ledger.transfer("2026-11-20", 30000, acc[2]!!, acc[3]!!, "还款")
    ok("transfer (asset -> liability) balances", Ledger.balanced(repay, acc), repay.postings.toString())
    ok("repay lowers the liability", repay.postings.first { it.accountId == 3L }.amountMinor == -30000L)
    ok(
        "transfer (asset -> liability) keeps net assets",
        Ledger.netAssets(acc.values, listOf(repay)) == 0L,
        "got ${Ledger.netAssets(acc.values, listOf(repay))}"
    )

    // 跨类型：负债 → 资产（借入），负债增加、资产增加，净资产不变
    val draw = Ledger.transfer("2026-11-20", 20000, acc[3]!!, acc[2]!!, "借入")
    ok("transfer (liability -> asset) balances", Ledger.balanced(draw, acc), draw.postings.toString())
    ok("draw raises the liability", draw.postings.first { it.accountId == 3L }.amountMinor == 20000L)
    ok("transfer (liability -> asset) keeps net assets", Ledger.netAssets(acc.values, listOf(draw)) == 0L)

    // 净资产：资产 +，负债 −
    val all = listOf(exp, inc, transfer)
    val net = Ledger.netAssets(acc.values, all)
    ok("net assets = income - expense", net == 120000L - 1490L, "got $net")

    // 月度口径只算当月
    val prev = Ledger.expense("2026-10-01", 1000, 4, 1)
    ok(
        "month total isolates the month",
        Ledger.monthTotal(acc.values, all + prev, java.time.YearMonth.of(2026, 11), AccType.EXPENSE) == 1490L
    )
    ok(
        "income total positive",
        Ledger.monthTotalAll(acc.values, all, AccType.INCOME) == 120000L
    )

    // 反冲：金额取反、仍平衡、净额归零
    val rev = Ledger.reversal(exp, 99, 0)
    ok("reversal balances", Ledger.balanced(rev, acc))
    ok("reversal links back", rev.reversalOf == exp.id)
    ok("reversal keeps the original date", rev.date == exp.date, "got ${rev.date} vs ${exp.date}")
    ok(
        "reversal nets to zero",
        Ledger.monthTotal(acc.values, all + rev, java.time.YearMonth.of(2026, 11), AccType.EXPENSE) == 0L
    )
    ok("reversed entry hidden", Ledger.visible(listOf(exp, rev)).isEmpty())
    ok("reversal itself hidden", Ledger.visible(listOf(exp, rev)).none { it.id == 99L })

    // 非法凭证
    val bad = Entry(0, "2026-11-21", postings = listOf(Posting(4, 1000), Posting(1, -900)))
    ok("unbalanced rejected", Ledger.validate(bad, acc) == "unbalanced")
    val group = Entry(0, "2026-11-21", postings = listOf(Posting(7, 1000), Posting(1, -1000)))
    ok("group account rejected", Ledger.validate(group, acc) == "group-account")
    val single = Entry(0, "2026-11-21", postings = listOf(Posting(4, 1000)))
    ok("single leg rejected", Ledger.validate(single, acc) == "postings<2")
    ok(
        "bad date rejected",
        Ledger.validate(Entry(0, "2026-13-40", postings = listOf(Posting(4, 1), Posting(1, -1))), acc) == "bad-date"
    )

    // 期初余额：资产建立余额 → 净资产增加；负债建立余额 → 净资产减少
    val openAsset = Ledger.opening("2026-11-01", 1, AccType.ASSET, 500000, 6, "期初")!!
    ok("opening (asset) balances", Ledger.balanced(openAsset, acc))
    ok(
        "opening (asset) raises net assets",
        Ledger.netAssets(acc.values, listOf(openAsset)) == 500000L
    )
    val openLiab = Ledger.opening("2026-11-01", 3, AccType.LIABILITY, 200000, 6, "期初")!!
    ok("opening (liability) balances", Ledger.balanced(openLiab, acc))
    ok(
        "opening (liability) lowers net assets",
        Ledger.netAssets(acc.values, listOf(openAsset, openLiab)) == 300000L
    )
    ok("opening of zero is a no-op", Ledger.opening("2026-11-01", 1, AccType.ASSET, 0, 6) == null)

    // 试算平衡 + 会计等式：借方合计 = 贷方合计，且 净资产 = 权益 + 收入 − 支出
    val (d1, c1) = Ledger.trialBalance(acc.values, listOf(exp))
    ok("trial balance: single expense is a debit", d1 == 1490L && c1 == 1490L, "d=$d1 c=$c1")

    val book = all + listOf(repay, draw, openAsset, openLiab)
    val (debit, credit) = Ledger.trialBalance(acc.values, book)
    ok("trial balance: debits = credits", debit == credit, "debit=$debit credit=$credit")

    val bal = Ledger.balances(book)
    val equity = Ledger.typeTotal(acc.values, bal, AccType.EQUITY)
    val income = Ledger.typeTotal(acc.values, bal, AccType.INCOME)
    val expense = Ledger.typeTotal(acc.values, bal, AccType.EXPENSE)
    ok(
        "accounting equation: net = equity + income - expense",
        Ledger.netAssets(acc.values, book) == equity + income - expense,
        "net=${Ledger.netAssets(acc.values, book)} rhs=${equity + income - expense}"
    )
    ok(
        "typeTotal (asset) matches balances",
        Ledger.typeTotal(acc.values, bal, AccType.ASSET) == (bal[1] ?: 0L) + (bal[2] ?: 0L)
    )

    // 周期/分期：首次到期、按月推进、分期记满即停、补记日期用到期日
    val start = java.time.LocalDate.of(2026, 1, 31)
    ok(
        "firstDue clamps to month end",
        Recurring.firstDue(start, 31) == java.time.LocalDate.of(2026, 1, 31)
    )
    ok(
        "firstDue rolls past the current month",
        Recurring.firstDue(java.time.LocalDate.of(2026, 1, 15), 10) == java.time.LocalDate.of(2026, 2, 10)
    )

    val forever = RecurringRule(
        id = 1, name = "房租", categoryId = 4, accountId = 1, amountMinor = 300000,
        dayOfMonth = 31, totalCount = 0, nextDate = "2026-01-31"
    )
    val feb = Recurring.advance(forever)
    ok("advance moves to next month", feb.nextDate == "2026-02-28", feb.nextDate)
    ok("forever stays active", feb.active)

    val installments = RecurringRule(
        id = 2, name = "手机分期", categoryId = 4, accountId = 1, amountMinor = 50000,
        dayOfMonth = 1, totalCount = 2, nextDate = "2026-01-01"
    )
    val due = Recurring.dueEntries(java.time.LocalDate.of(2026, 3, 5), listOf(installments), acc)
    ok("installments stop at totalCount", due.size == 2, "got ${due.size}")
    ok(
        "due entries use the due date",
        due.first().second.date == "2026-01-01" && due.last().second.date == "2026-02-01",
        due.map { it.second.date }.toString()
    )
    ok(
        "caught-up rule posts nothing",
        Recurring.dueEntries(java.time.LocalDate.of(2026, 3, 5), listOf(forever.copy(nextDate = "2026-03-31")), acc).isEmpty()
    )
    ok(
        "paused rule posts nothing",
        Recurring.dueEntries(java.time.LocalDate.of(2026, 3, 5), listOf(forever.copy(active = false)), acc).isEmpty()
    )
    // 频率：每周 / 每年
    val monday = java.time.LocalDate.of(2026, 11, 26)   // 周四
    val weeklyFirst = Recurring.firstDue(monday, Recurring.WEEKLY, 1, 1, 1)   // 下周一
    ok("weekly firstDue picks the next Monday", weeklyFirst.toString() == "2026-11-30", weeklyFirst.toString())
    val weeklyRule = RecurringRule(
        id = 90, name = "gym", categoryId = 4, accountId = 1, amountMinor = 5000,
        freq = Recurring.WEEKLY, dayOfMonth = 1, weekday = 1, nextDate = "2026-11-30"
    )
    val weeklyNext = Recurring.advance(weeklyRule)
    ok("weekly advance adds 7 days", weeklyNext.nextDate == "2026-12-07", weeklyNext.nextDate)

    val yearlyStart = java.time.LocalDate.of(2026, 3, 1)
    val yearlyFirst = Recurring.firstDue(yearlyStart, Recurring.YEARLY, 15, 11, 1)
    ok("yearly firstDue rolls to this year", yearlyFirst.toString() == "2026-11-15", yearlyFirst.toString())
    val yearlyFirstPast = Recurring.firstDue(yearlyStart, Recurring.YEARLY, 15, 1, 1)
    ok("yearly firstDue rolls to next year", yearlyFirstPast.toString() == "2027-01-15", yearlyFirstPast.toString())
    val yearlyRule = RecurringRule(
        id = 91, name = "insurance", categoryId = 4, accountId = 1, amountMinor = 120000,
        freq = Recurring.YEARLY, dayOfMonth = 31, monthOfYear = 2, nextDate = "2026-02-28"
    )
    val yearlyNext = Recurring.advance(yearlyRule)
    ok("yearly advance clamps Feb 31 to Feb 28", yearlyNext.nextDate == "2027-02-28", yearlyNext.nextDate)
    ok(
        "yearly due posts on its date",
        Recurring.dueEntries(java.time.LocalDate.of(2026, 3, 5), listOf(yearlyRule), acc).size == 1
    )

    // 金额输入框的四则运算（记账页内置键盘的面板）
    ok("calc: plain number", Calc.eval("12.5") == 12.5)
    ok("calc: precedence", Calc.eval("2+3*4") == 14.0, "${Calc.eval("2+3*4")}")
    ok("calc: division", Calc.eval("10/4") == 2.5)
    ok("calc: decimals", Calc.eval("1.5*2") == 3.0)
    ok("calc: chained", Calc.eval("100-30-20") == 50.0)
    ok("calc: full-width symbols", Calc.eval("6×7") == 42.0)
    ok("calc: trailing operator is invalid", Calc.eval("12+") == null)
    ok("calc: double operator is invalid", Calc.eval("12++3") == null)
    ok("calc: divide by zero is invalid", Calc.eval("5/0") == null)
    ok("calc: empty is invalid", Calc.eval("") == null)
    ok("calc: two dots is invalid", Calc.eval("1.2.3") == null)
    ok("calc: leading minus allowed", Calc.eval("-5+8") == 3.0)
    ok("calc: format drops .00", Calc.format(25.0) == "25", Calc.format(25.0))
    ok("calc: format keeps cents", Calc.format(12.5) == "12.5", Calc.format(12.5))
    ok("calc: format two decimals", Calc.format(1234.56) == "1234.56", Calc.format(1234.56))
    ok("calc: hasOperator", Calc.hasOperator("12.5*2") && !Calc.hasOperator("12.5"))
    // 括号
    ok("calc: parens", Calc.eval("(1+2)*3") == 9.0, "${Calc.eval("(1+2)*3")}")
    ok("calc: nested parens", Calc.eval("((2+3))*2") == 10.0, "${Calc.eval("((2+3))*2")}")
    ok("calc: parens change precedence", Calc.eval("2*(3+4)") == 14.0)
    ok("calc: unary minus in parens", Calc.eval("-(3+2)") == -5.0, "${Calc.eval("-(3+2)")}")
    ok("calc: unbalanced open", Calc.eval("(1+2") == null)
    ok("calc: unbalanced close", Calc.eval("12)") == null)
    ok("calc: empty parens", Calc.eval("()") == null)
    ok("calc: division inside parens", Calc.eval("(10-4)/3") == 2.0)
    ok("calc: openParens count", Calc.openParens("(1+2") == 1 && Calc.openParens("(1+2)") == 0)


    val after = Recurring.finalState(forever, java.time.LocalDate.of(2026, 4, 1))
    ok("finalState catches up", after.doneCount == 3 && after.nextDate == "2026-04-30", after.toString())

    // 凭证 CSV：两腿 1 行、多腿 N−1 行，按 Entry ID 能原样拼回来
    val label = { a: Account -> a.name }
    // 凭证 CSV 带上维度与标签
    val dimEntry = Ledger.expense("2026-11-23", 5000, 4, 1, "出差打车", 7L, 8L)
        .copy(id = 1004)
    val dimRows = Vouchers.rowsOf(
        dimEntry, acc, label,
        projects = mapOf(7L to "项目甲"), merchants = mapOf(8L to "商户乙"),
        tags = listOf("出差", "报销")
    )
    ok(
        "csv row carries project and merchant",
        dimRows.size == 1 && dimRows[0].project == "项目甲" && dimRows[0].merchant == "商户乙",
        dimRows.toString()
    )
    ok("csv row carries tags", dimRows[0].tags == listOf("出差", "报销"), dimRows[0].tags.toString())
    val backDim = Vouchers.entryOf(
        dimRows, Vouchers.accountIndex(acc.values),
        projectIds = mapOf("项目甲" to 7L), merchantIds = mapOf("商户乙" to 8L)
    )
    val backSubject = backDim?.postings?.firstOrNull { acc[it.accountId]?.isExpenseSide == true }
    ok(
        "dims land on the category leg after import",
        backSubject?.projectId == 7L && backSubject?.merchantId == 8L,
        backSubject.toString()
    )
    val csvDims = Vouchers.read(Vouchers.write(dimRows, "¥", "CNY"))
    ok(
        "dims and tags survive the csv round-trip",
        csvDims != null && csvDims[0].project == "项目甲" &&
            csvDims[0].merchant == "商户乙" && csvDims[0].tags == listOf("出差", "报销"),
        csvDims?.firstOrNull()?.toString() ?: "null"
    )

    val twoLeg = Ledger.expense("2026-11-21", 1490, 4, 1, "午饭").copy(id = 1001)
    val twoRows = Vouchers.rowsOf(twoLeg, acc, label)
    ok("two-leg entry exports one row", twoRows.size == 1, twoRows.toString())
    val backTwo = Vouchers.entryOf(twoRows, Vouchers.accountIndex(acc.values))
    ok(
        "two-leg row round-trips",
        backTwo != null && backTwo.postings.sumOf { it.amountMinor } == twoLeg.postings.sumOf { it.amountMinor },
        backTwo?.postings?.toString() ?: "null"
    )

    val multi = Entry(
        id = 1002, date = "2026-11-22", memo = "拼单",
        postings = listOf(Posting(4, 1490), Posting(1, -1000), Posting(2, -490))
    )
    val multiRows = Vouchers.rowsOf(multi, acc, label)
    ok("three-leg entry exports two rows", multiRows.size == 2, multiRows.toString())
    val backMulti = Vouchers.entryOf(multiRows, Vouchers.accountIndex(acc.values))
    ok("multi-leg rows round-trip", backMulti != null && Ledger.balanced(backMulti, acc), backMulti?.postings?.toString() ?: "null")

    val transferRows = Vouchers.rowsOf(transfer.copy(id = 1003), acc, label)
    ok("transfer exports one row", transferRows.size == 1 && transferRows[0].type == "transfer", transferRows.toString())
    val backTransfer = Vouchers.entryOf(transferRows, Vouchers.accountIndex(acc.values))
    ok("transfer row round-trips", backTransfer != null && Ledger.balanced(backTransfer, acc))

    // 导出侧对齐 Sprouts 的约定：转账写 Account receivable、折扣单列一行、退款是正数 Expense
    val transferTo = label(acc[transfer.postings.first { it.amountMinor > 0 }.accountId]!!)
    val transferFrom = label(acc[transfer.postings.first { it.amountMinor < 0 }.accountId]!!)
    ok(
        "transfer puts the destination in Account receivable",
        transferRows[0].receivable == transferTo && transferRows[0].account.isEmpty(),
        transferRows[0].toString()
    )
    val transferCells = Vouchers.write(transferRows, "¥", "CNY")
        .toString(Charsets.UTF_16LE).removePrefix("\uFEFF").split('\n')[1].split('\t')
    ok(
        "transfer row leaves Account empty on disk",
        transferCells.size >= 10 && transferCells[7].isEmpty() &&
            transferCells[8] == transferFrom && transferCells[9] == transferTo,
        transferCells.joinToString("|")
    )

    val disc = Ledger.expense("2026-11-24", 10000, 4, 1, "满减")
        .copy(id = 1005, discountMinor = 1000, discountNote = "满 100 减 10")
    val discRows = Vouchers.rowsOf(disc, acc, label)
    ok(
        "discount adds a Transfer/Discount row",
        discRows.size == 2 && discRows[1].type == "transfer" &&
            discRows[1].category == Vouchers.DISCOUNT_CATEGORY &&
            discRows[1].discount && discRows[1].amountMinor == 1000L,
        discRows.toString()
    )
    val discBack = Vouchers.read(Vouchers.write(discRows, "¥", "CNY"))
    ok(
        "discount row keeps the entry id when read back",
        discBack != null && discBack.size == 2 && discBack.count { it.discount } == 1 &&
            discBack.first { it.discount }.entryId == 1005L,
        discBack?.toString() ?: "null"
    )
    val discEntry = discBack?.let { Vouchers.groupByEntry(it) }
        ?.mapNotNull { Vouchers.entryOf(it, Vouchers.accountIndex(acc.values)) }?.firstOrNull()
    ok(
        "discount survives the csv round-trip",
        discEntry != null && discEntry.discountMinor == 1000L && discEntry.discountNote == "满 100 减 10",
        discEntry?.toString() ?: "null"
    )

    // 时刻：Date time 列要从 time_min 写出来，回读再挂回去（Sprouts 导入的分钟不能丢）
    val timed = Ledger.expense("2026-11-21", 1490, 4, 1, "下午茶")
        .copy(id = 1010, timeMin = "18:18")
    val timedRows = Vouchers.rowsOf(timed, acc, label)
    val timedCells = Vouchers.write(timedRows, "¥", "CNY")
        .toString(Charsets.UTF_16LE).removePrefix("\uFEFF").split('\n')[1].split('\t')
    ok(
        "date time column carries the minute",
        timedCells.size >= 13 && timedCells[12] == "2026-11-21 18:18",
        timedCells.getOrNull(12) ?: "missing"
    )
    val timedBack = Vouchers.read(Vouchers.write(timedRows, "¥", "CNY"))
        ?.let { Vouchers.groupByEntry(it) }
        ?.mapNotNull { Vouchers.entryOf(it, Vouchers.accountIndex(acc.values)) }
        ?.firstOrNull()
    ok(
        "minute survives the csv round-trip",
        timedBack != null && timedBack.timeMin == "18:18" && timedBack.date == "2026-11-21",
        timedBack?.toString() ?: "null"
    )

    // 外币：Amount 写**原币**、Currency 写币种、Currency rate 写快照。
    // 只写本位币金额的话，导出的文件再导回来，一笔 10 美元的账会变成一笔人民币账。
    val fxAcc = acc + listOf(
        Account(20, "Visa USD", AccType.ASSET, currency = "USD"),
        Account(21, "ICBC USD", AccType.LIABILITY, currency = "USD")
    ).associateBy { it.id }
    val fxExp = Ledger.expenseFx("2026-11-25", 1000, "USD", 7_100_000L, 4, 20, "咖啡")
        .copy(id = 1020)
    ok("fx expense balances", Ledger.balanced(fxExp, fxAcc), fxExp.postings.toString())
    val fxRows = Vouchers.rowsOf(fxExp, fxAcc, label, base = "CNY")
    ok(
        "fx row carries currency, original amount and rate",
        fxRows.size == 1 && fxRows[0].currency == "USD" &&
            fxRows[0].amountMinor == -1000L && fxRows[0].baseMinor == -7100L &&
            fxRows[0].rateMicro == 7_100_000L,
        fxRows.toString()
    )
    val fxCells = Vouchers.write(fxRows, "¥", "CNY")
        .toString(Charsets.UTF_16LE).removePrefix("\uFEFF").split('\n')[1].split('\t')
    ok(
        "fx row writes Amount in the original currency",
        fxCells.size > 3 && fxCells[1] == "USD" && fxCells[2] == "-$10.00" && fxCells[3] == "7.1",
        fxCells.take(4).joinToString("|")
    )
    val fxBack = Vouchers.read(Vouchers.write(fxRows, "¥", "CNY"))
        ?.let { Vouchers.groupByEntry(it) }
        ?.mapNotNull { Vouchers.entryOf(it, Vouchers.accountIndex(fxAcc.values), base = "CNY") }
        ?.firstOrNull()
    val fxLeg = fxBack?.postings?.firstOrNull { it.accountId == 20L }
    ok(
        "fx leg keeps original amount, currency and rate",
        fxLeg != null && fxLeg.origMinor == -1000L && fxLeg.origCurrency == "USD" &&
            fxLeg.rateMicro == 7_100_000L && fxLeg.amountMinor == -7100L,
        fxLeg.toString()
    )
    ok(
        "fx entry still balances after the round-trip",
        fxBack != null && Ledger.balanced(fxBack, fxAcc) &&
            fxBack.postings.sumOf { it.amountMinor } == fxExp.postings.sumOf { it.amountMinor },
        fxBack?.postings?.toString() ?: "null"
    )

    // 汇率写盘不能用固定的 %.4f：0.04755 写成 0.0476 会让本位币金额差几分、凭证不平
    val jpy = Ledger.expenseFx("2026-11-25", 123400, "JPY", 47_550L, 4, 20, "拉面").copy(id = 1021)
    val jpyCells = Vouchers.write(Vouchers.rowsOf(jpy, fxAcc, label, base = "CNY"), "¥", "CNY")
        .toString(Charsets.UTF_16LE).removePrefix("\uFEFF").split('\n')[1].split('\t')
    ok("rate keeps five decimals", jpyCells.size > 3 && jpyCells[3] == "0.04755", jpyCells.getOrNull(3) ?: "missing")
    val jpyBack = Vouchers.read(Vouchers.write(Vouchers.rowsOf(jpy, fxAcc, label, base = "CNY"), "¥", "CNY"))
        ?.let { Vouchers.groupByEntry(it) }
        ?.mapNotNull { Vouchers.entryOf(it, Vouchers.accountIndex(fxAcc.values), base = "CNY") }
        ?.firstOrNull()
    ok(
        "jpy entry round-trips at the same rate",
        jpyBack != null && Ledger.balanced(jpyBack, fxAcc) &&
            jpyBack.postings.first { it.accountId == 20L }.rateMicro == 47_550L,
        jpyBack?.postings?.toString() ?: "null"
    )

    // 调用方没告诉本位币时，行上仍然带着分录自己的币种；
    // 真正决定「写哪个币」的是 write() 收到的 currencyCode —— 两者相同就收敛成本币行
    val plainRows = Vouchers.rowsOf(fxExp, fxAcc, label)
    val plainCells = Vouchers.write(plainRows, "¥", "CNY")
        .toString(Charsets.UTF_16LE).removePrefix("\uFEFF").split('\n')[1].split('\t')
    ok(
        "a row still knows its own currency when the caller omits the base",
        plainCells.size > 3 && plainCells[1] == "USD" &&
            plainCells[2] == "-$10.00" && plainCells[3] == "7.1",
        plainCells.take(4).joinToString("|")
    )

    // 跨币种转账：原币记在币种不同的那一侧，回导要还原到同一条腿
    val xfer = Ledger.transferFx(
        "2026-11-26", 7100, "USD", 7_100_000L, acc[1]!!, fxAcc[20]!!, "换汇", origIsFrom = false
    ).copy(id = 1022)
    ok("cross-currency transfer balances", Ledger.balanced(xfer, fxAcc), xfer.postings.toString())
    val xferRows = Vouchers.rowsOf(xfer, fxAcc, label, base = "CNY")
    ok(
        "cross-currency transfer writes the foreign side",
        xferRows.size == 1 && xferRows[0].currency == "USD" &&
            xferRows[0].amountMinor == 1000L && xferRows[0].baseMinor == 7100L,
        xferRows.toString()
    )
    val xferBack = Vouchers.read(Vouchers.write(xferRows, "¥", "CNY"))
        ?.let { Vouchers.groupByEntry(it) }
        ?.mapNotNull { Vouchers.entryOf(it, Vouchers.accountIndex(fxAcc.values), base = "CNY") }
        ?.firstOrNull()
    val xferToLeg = xferBack?.postings?.firstOrNull { it.accountId == 20L }
    ok(
        "cross-currency transfer round-trips",
        xferBack != null && Ledger.balanced(xferBack, fxAcc) &&
            xferToLeg != null && xferToLeg.origCurrency == "USD" && xferToLeg.origMinor == 1000L &&
            xferBack.postings.sumOf { it.amountMinor } == 0L,
        xferBack?.postings?.toString() ?: "null"
    )

    // 重标历史时残差会补到某条腿上：这条腿的 amount 与 baseOf(orig, rate) 差一分，
    // 所以只有「原币 + 汇率」两列是不够的，得把本位币金额也写进文件
    val residual = Entry(
        id = 1030, date = "2026-11-27", memo = "残差",
        postings = listOf(
            Posting(4, 7101),
            Posting(20, -7101, origMinor = -1000, origCurrency = "USD", rateMicro = 7_100_000L)
        )
    )
    val residualRows = Vouchers.rowsOf(residual, fxAcc, label, base = "CNY")
    val residualBack = Vouchers.read(Vouchers.write(residualRows, "¥", "CNY"))
        ?.let { Vouchers.groupByEntry(it) }
        ?.mapNotNull { Vouchers.entryOf(it, Vouchers.accountIndex(fxAcc.values), base = "CNY") }
        ?.firstOrNull()
    ok(
        "residual legs round-trip exactly (base amount column)",
        residualBack != null && residualBack.postings == residual.postings,
        residualBack?.postings?.toString() ?: "null"
    )
    // 没有 Base amount 列的老文件（第三方 / 3.28 之前导的）仍回落到 orig × rate
    val noBaseRows = residualRows.map { it.copy(baseMinor = 0L) }
    val noBaseBack = Vouchers.entryOf(noBaseRows, Vouchers.accountIndex(fxAcc.values), base = "CNY")
    ok(
        "without the base column the amount falls back to orig x rate",
        noBaseBack != null &&
            noBaseBack.postings.first { it.accountId == 20L }.amountMinor == -7100L,
        noBaseBack?.postings?.toString() ?: "null"
    )

    // 老导出把这一列写死 00:00：那是占位符，回读不能变成「午夜记账」
    val noTime = Ledger.expense("2026-11-21", 1490, 4, 1, "午饭").copy(id = 1011)
    val noTimeCells = Vouchers.write(Vouchers.rowsOf(noTime, acc, label), "¥", "CNY")
        .toString(Charsets.UTF_16LE).removePrefix("\uFEFF").split('\n')[1].split('\t')
    ok(
        "entry without a minute still writes 00:00",
        noTimeCells.size >= 13 && noTimeCells[12] == "2026-11-21 00:00",
        noTimeCells.getOrNull(12) ?: "missing"
    )
    val noTimeBack = Vouchers.read(Vouchers.write(Vouchers.rowsOf(noTime, acc, label), "¥", "CNY"))
        ?.let { Vouchers.groupByEntry(it) }
        ?.mapNotNull { Vouchers.entryOf(it, Vouchers.accountIndex(acc.values)) }
        ?.firstOrNull()
    ok(
        "00:00 reads back as no time at all",
        noTimeBack != null && noTimeBack.timeMin.isEmpty(),
        noTimeBack?.toString() ?: "null"
    )

    // 转账也要带时刻（转账凭证没有费用腿，走的是另一条分支）
    val timedTransfer = Ledger.transfer("2026-11-20", 50000, acc[2]!!, acc[1]!!, "取现")
        .copy(id = 1012, timeMin = "09:05")
    val timedTransferBack = Vouchers.read(Vouchers.write(Vouchers.rowsOf(timedTransfer, acc, label), "¥", "CNY"))
        ?.let { Vouchers.groupByEntry(it) }
        ?.mapNotNull { Vouchers.entryOf(it, Vouchers.accountIndex(acc.values)) }
        ?.firstOrNull()
    ok(
        "transfer keeps its minute",
        timedTransferBack != null && timedTransferBack.timeMin == "09:05",
        timedTransferBack?.toString() ?: "null"
    )

    // ---- 文件本位币（切过本位币之后的文件不能按当前本位币硬读）
    // 用 transfer 行来测：单行、金额符号明确，不依赖「支出/收入腿」的推导
    val usdTransfer = Ledger.transfer("2026-11-22", 100, acc[2]!!, acc[1]!!, "取现").copy(id = 2002)
    // 模拟「这份文件是本位币 = USD 时导出的」：100 分 = 1 美元
    val usdRows = Vouchers.rowsOf(usdTransfer, acc, label).map {
        it.copy(amountMinor = 100, baseMinor = 100, rateMicro = 1_000_000L, baseCurrency = "USD")
    }
    val cnyRates = mapOf("USD" to 6_680_500L, "CNY" to 1_000_000L)
    val crossBase = Vouchers.entryOf(
        usdRows, Vouchers.accountIndex(acc.values), base = "CNY", rates = cnyRates
    )
    ok(
        "cross-base import converts the base amount",
        crossBase != null && crossBase.baseCurrency == "CNY" &&
            crossBase.postings.any { it.amountMinor == 668L } &&
            crossBase.postings.any { it.amountMinor == -668L },
        crossBase?.postings?.toString() ?: "null"
    )
    ok(
        "cross-base import keeps the entry balanced",
        crossBase != null && crossBase.postings.sumOf { it.amountMinor } == 0L,
        crossBase?.postings?.toString() ?: "null"
    )
    // 缺汇率不能按 1.0 兜底：宁可跳过，也不能把 1 美元记成 1 人民币
    ok(
        "cross-base import without a rate is skipped",
        Vouchers.entryOf(
            usdRows, Vouchers.accountIndex(acc.values), base = "CNY", rates = emptyMap()
        ) == null
    )
    // 老文件没有这一列：行为不变（按当前本位币理解，不再折算）
    val legacyRows = usdRows.map { it.copy(baseCurrency = "") }
    val legacyBack = Vouchers.entryOf(
        legacyRows, Vouchers.accountIndex(acc.values), base = "CNY", rates = cnyRates
    )
    ok(
        "a file without the base column keeps the old behaviour",
        legacyBack != null &&
            legacyBack.postings.any { it.amountMinor == 100L } &&
            legacyBack.postings.any { it.amountMinor == -100L },
        legacyBack?.postings?.toString() ?: "null"
    )
    // 导出要带上文件本位币
    val baseCurCells = Vouchers.write(Vouchers.rowsOf(noTime, acc, label), "¥", "CNY")
        .toString(Charsets.UTF_16LE).removePrefix("\uFEFF").split('\n')[0].split('\t')
    ok(
        "csv header carries the base currency column",
        baseCurCells.last() == Vouchers.BASE_CURRENCY_HEADER,
        baseCurCells.last()
    )
    val baseCurBack = Vouchers.read(Vouchers.write(Vouchers.rowsOf(noTime, acc, label), "¥", "CNY"))
    ok(
        "csv rows carry the file base currency",
        baseCurBack != null && baseCurBack.isNotEmpty() && baseCurBack.all { it.baseCurrency == "CNY" },
        baseCurBack?.firstOrNull()?.baseCurrency ?: "null"
    )

    // 多行备注：写成文件再读回不能被拆成两条记录（真实账本里就有三行备注的凭证）
    val multiline = Entry(
        id = 1009, date = "2026-11-27", memo = "第一行\n第二行",
        postings = listOf(Posting(4, 2000), Posting(1, -2000))
    )
    val mlRows = Vouchers.rowsOf(multiline, acc, label)
    val mlBack = Vouchers.read(Vouchers.write(mlRows, "¥", "CNY"))
    ok(
        "multi-line note survives write/read",
        mlBack != null && mlBack.size == 1 && mlBack[0].note == "第一行\n第二行" &&
            mlBack[0].entryId == 1009L,
        mlBack?.toString() ?: "null"
    )

    // 同名科目：支出「其他」与收入「其他」按 Type 各自回读，不会串成另一类
    val dup = acc.values + Account(8, "其他", AccType.EXPENSE) + Account(9, "其他", AccType.INCOME)
    val dupIndex = Vouchers.accountIndex(dup)
    val dupExp = Vouchers.entryOf(
        listOf(VoucherRow("expense", -1000, "其他", "现金", "", "2026-11-26", "x", 1007)),
        dupIndex
    )
    ok(
        "ambiguous name resolves to the expense subject",
        dupExp?.postings?.first()?.accountId == 8L,
        dupExp?.postings?.toString() ?: "null"
    )
    val dupInc = Vouchers.entryOf(
        listOf(VoucherRow("income", 1000, "其他", "现金", "", "2026-11-26", "x", 1008)),
        dupIndex
    )
    ok(
        "ambiguous name resolves to the income subject",
        dupInc?.postings?.first()?.accountId == 9L,
        dupInc?.postings?.toString() ?: "null"
    )

    // 退款：Sprouts 用「正数 Expense」表示，导出也必须是正数并且带负号就错
    val refundEntry = Ledger.refund(
        exp.copy(id = 1001), 500, 1, 4, "2026-11-25", income = false, memo = "退款"
    ).copy(id = 1006)
    val refundRows = Vouchers.rowsOf(refundEntry, acc, label)
    ok(
        "refund exports as a positive expense",
        refundRows.size == 1 && refundRows[0].type == "expense" && refundRows[0].amountMinor == 500L,
        refundRows.toString()
    )
    val refundCells = Vouchers.write(refundRows, "¥", "CNY")
        .toString(Charsets.UTF_16LE).removePrefix("\uFEFF").split('\n')[1].split('\t')
    ok("refund amount has no minus sign on disk", refundCells[2] == "¥5.00", refundCells[2])

    // 写出去再读回来：行数、Entry ID、金额都不变
    val bytes = Vouchers.write(twoRows + multiRows + transferRows, "¥", "CNY")
    val readBack = Vouchers.read(bytes)
    ok("csv round-trip keeps rows", readBack != null && readBack.size == 4, "${readBack?.size}")
    ok(
        "csv round-trip keeps entry ids",
        readBack != null && readBack.map { it.entryId }.distinct().sorted() == listOf(1001L, 1002L, 1003L),
        readBack?.map { it.entryId }?.toString() ?: "null"
    )


    // ---- 同步冲突判定
    run {
        val acc = mapOf(
            1L to Account(1, "餐饮", AccType.EXPENSE, null, false, false, 0, "food"),
            2L to Account(2, "现金", AccType.ASSET)
        )
        val base = Ledger.expense("2026-11-01", 1000, 1, 2, "a").copy(id = 42L, updatedAt = 100L)
        val newerLocal = base.copy(updatedAt = 300L, memo = "local")
        val newerRemote = base.copy(updatedAt = 400L, memo = "remote")
        // 与本机同内容、只是时间戳不同 —— 不算冲突
        val sameContent = newerLocal.copy(updatedAt = 400L)

        ok("conflict: neither side touched", !Ledger.isConflict(base, base.copy(updatedAt = 90L), 200L))
        ok("conflict: only local touched", !Ledger.isConflict(newerLocal, base, 200L))
        ok("conflict: only remote touched", !Ledger.isConflict(base.copy(updatedAt = 50L), newerRemote, 200L))
        ok("conflict: both touched, both newer", Ledger.isConflict(newerLocal, newerRemote, 200L))
        ok("conflict: same content is not a conflict", !Ledger.isConflict(newerLocal, sameContent, 200L))
        ok("conflict: identical content is not a conflict", !Ledger.isConflict(base, sameContent, 200L))
        ok("conflict: unknown last sync still detects", Ledger.isConflict(newerLocal, newerRemote, 0L))
        // 派生字段也算内容差异
        ok(
            "conflict: discount change counts",
            Ledger.isConflict(newerLocal, newerRemote.copy(discountMinor = 100L), 200L)
        )
        ok("differs: postings equality", Ledger.differs(base, base.copy(updatedAt = 999L)) == false)
        ok("differs: memo", Ledger.differs(base, base.copy(memo = "x")))
    // 分录顺序不算「变了」：CSV 回导时科目腿一定排最前，顺序差异不该让重复导入报更新
    ok(
        "differs: posting order is not a change",
        Ledger.differs(base, base.copy(postings = base.postings.reversed())) == false
    )
    ok(
        "differs: amount change is still a change",
        Ledger.differs(base, base.copy(postings = base.postings.mapIndexed { i, p ->
            if (i == 0) p.copy(amountMinor = p.amountMinor + 1) else p
        }))
    )
        // 账户表用于校验，这里只确认凭证本身合法
        ok("conflict fixture balanced", Ledger.validate(base, acc) == null)
    }
    // ---- 新增频率：每两周 / 按工作日
    run {
        val fri = java.time.LocalDate.of(2026, 11, 27)   // 周五
        val sat = java.time.LocalDate.of(2026, 11, 28)
        ok(
            "biweekly firstDue lands on the weekday",
            Recurring.firstDue(fri, Recurring.BIWEEKLY, 1, 1, 1) == java.time.LocalDate.of(2026, 11, 30),
            Recurring.firstDue(fri, Recurring.BIWEEKLY, 1, 1, 1).toString()
        )
        ok(
            "workday firstDue skips the weekend",
            Recurring.firstDue(sat, Recurring.WEEKDAY, 1, 1, 1) == java.time.LocalDate.of(2026, 11, 30),
            Recurring.firstDue(sat, Recurring.WEEKDAY, 1, 1, 1).toString()
        )
        ok(
            "workday advance skips the weekend",
            Recurring.nextWeekday(fri.plusDays(1)) == java.time.LocalDate.of(2026, 11, 30),
            Recurring.nextWeekday(fri.plusDays(1)).toString()
        )
        val rule = RecurringRule(
            id = 1L, name = "x", categoryId = 1L, accountId = 2L, amountMinor = 100L,
            freq = Recurring.MONTHLY, nextDate = "2026-11-27"
        )
        val bi = Recurring.advance(rule.copy(freq = Recurring.BIWEEKLY))
        ok(
            "biweekly advance adds two weeks then skips weekend",
            bi.nextDate == "2026-12-11",
            bi.nextDate
        )
        val wd = Recurring.advance(rule.copy(freq = Recurring.WEEKDAY))
        ok("workday advance from Friday gives Monday", wd.nextDate == "2026-11-30", wd.nextDate)
    }
    // ---- Sprouts 的 Date time：时刻保留到分钟
    run {
        ok("time: 18:18", Vouchers.parseTime("2026-11-28 18:18") == "18:18")
        ok("time: 补零", Vouchers.parseTime("2026-11-28 9:05") == "09:05")
        ok("time: ISO T", Vouchers.parseTime("2026-11-28T07:30") == "07:30")
        ok("time: 只有日期", Vouchers.parseTime("2026-11-28") == "")
        ok("time: 越界小时", Vouchers.parseTime("2026-11-28 25:00") == "")
        ok("time: 空串", Vouchers.parseTime("") == "")
        // parseDate 仍只取日期，不能被时刻带偏
        ok("time: parseDate 不吃时刻", Vouchers.parseDate("2026-11-28 18:18") == "2026-11-28")
    }
    // ---- 退款对接（Sprouts 用正数 Expense 表示退款）
    run {
        val orig = RefundCandidate(id = 1L, date = "2026-11-25", merchantId = 10L, amountMinor = 7060)
        val orig2 = RefundCandidate(id = 2L, date = "2026-11-14", merchantId = 20L, amountMinor = 1000)
        val candidates = listOf(orig, orig2)

        val one = matchRefunds(listOf(RefundRequest(3526, "2026-11-26", 10L)), candidates)
        ok("refund: 同商户金额更小的原支出可退", one.size == 1 && one[0].second.id == 1L)

        val exact = matchRefunds(listOf(RefundRequest(1000, "2026-11-15", 20L)), candidates)
        ok("refund: 金额相等也能匹配", exact.size == 1 && exact[0].second.id == 2L)

        val tooBig = matchRefunds(listOf(RefundRequest(9999, "2026-11-26", 10L)), candidates)
        ok("refund: 退款金额大于原支出不匹配", tooBig.isEmpty())

        val future = matchRefunds(listOf(RefundRequest(1000, "2026-11-01", 20L)), candidates)
        ok("refund: 原支出日期晚于退款不匹配", future.isEmpty())

        val wrongMerchant = matchRefunds(listOf(RefundRequest(1000, "2026-11-26", 99L)), candidates)
        ok("refund: 商户不同不匹配", wrongMerchant.isEmpty())

        val noMerchant = matchRefunds(listOf(RefundRequest(1000, "2026-11-26", null)), candidates)
        // 无商户时只按金额+日期，取日期最近的一笔（11-25 比 11-14 更近）
        ok("refund: 退款无商户时按金额+日期取最近", noMerchant.size == 1 && noMerchant[0].second.id == 1L)

        val twice = matchRefunds(
            listOf(
                RefundRequest(500, "2026-11-26", 10L),
                RefundRequest(500, "2026-11-26", 10L)
            ),
            candidates
        )
        ok("refund: 同一笔原支出只用一次", twice.size == 1)
    }

    // ---- 维度筛选：多选 AND 语义
    run {
        val p1 = DimFilter(true, 1L, "项目A")
        val p2 = DimFilter(true, 2L, "项目B")
        val m1 = DimFilter(false, 10L, "商户甲")
        val m2 = DimFilter(false, 11L, "商户乙")
        val t1 = DimFilter(false, 100L, "标签X", isTag = true)
        val t2 = DimFilter(false, 101L, "标签Y", isTag = true)
        val dims = EntryDims(setOf(1L), setOf(10L), setOf(100L))

        ok("filter: 空筛选全通过", matchesFilters(emptyList(), dims))
        ok("filter: 项目命中", matchesFilters(listOf(p1), dims))
        ok("filter: 项目不命中", !matchesFilters(listOf(p2), dims))
        ok("filter: 商户命中", matchesFilters(listOf(m1), dims))
        ok("filter: 标签命中", matchesFilters(listOf(t1), dims))
        ok("filter: AND 全命中", matchesFilters(listOf(p1, m1, t1), dims))
        ok("filter: AND 缺一项即失败", !matchesFilters(listOf(p1, m2), dims))
        ok("filter: AND 标签不命中即失败", !matchesFilters(listOf(p1, t2), dims))
        ok("filter: 同一维度选两个值不可能同时命中", !matchesFilters(listOf(m1, m2), dims))
        ok("filter: 空 dims 只在不筛选时通过", matchesFilters(emptyList(), EntryDims()) && !matchesFilters(listOf(p1), EntryDims()))
    }

    // ---- 多币种：折算（v13 的地基，P0）
    run {
        // rates 的口径：1 单位某币 = rate/1e6 单位「当前本位币」；本位币自己 = 1e6
        val rates = mapOf("CNY" to MICRO, "USD" to 7_100_000L, "JPY" to 48_000L)
        ok("fx: 同币种原样返回", Ledger.convert(1234, "CNY", "CNY", rates) == 1234L)
        ok("fx: USD → CNY", Ledger.convert(1490, "USD", "CNY", rates) == 10579L)   // 14.90×7.1=105.79
        ok("fx: CNY → USD", Ledger.convert(10579, "CNY", "USD", rates) == 1490L)
        ok("fx: 交叉（USD → JPY）", Ledger.convert(100, "USD", "JPY", rates) == 14792L) // 7.1/0.048
        ok("fx: 缺 USD 时返回 null（不静默按 1.0）", Ledger.convert(100, "USD", "CNY", mapOf("CNY" to MICRO)) == null)
        ok("fx: 缺目标币种也返回 null", Ledger.convert(100, "CNY", "USD", mapOf("CNY" to MICRO)) == null)
        ok("fx: 负数按四舍五入", Ledger.convert(-1490, "USD", "CNY", rates) == -10579L)
        ok(
            "fx: 半分进位（HALF_UP）",
            Ledger.convert(1, "CNY", "USD", rates) == 0L && Ledger.convert(7, "CNY", "USD", rates) == 1L
        )
    }

    // ---- 外币记账（P1b）：原币 + 汇率 → 双金额
    run {
        val acc2 = accounts()
        // 14.90 USD，汇率 7.1 → 105.79 CNY
        val fx = Ledger.expenseFx("2026-12-07", 1490, "USD", 7_100_000L, 4, 2, "咖啡")
        ok("fx expense: 平衡", Ledger.balanced(fx, acc2), fx.postings.toString())
        ok("fx expense: 合法", Ledger.validate(fx, acc2) == null)
        ok("fx expense: 科目腿是本位币", fx.postings.first { it.accountId == 4L }.amountMinor == 10579L)
        val payer = fx.postings.first { it.accountId == 2L }
        ok("fx expense: 账户腿本位币为负", payer.amountMinor == -10579L, payer.toString())
        ok("fx expense: 账户腿带原币", payer.origMinor == -1490L && payer.origCurrency == "USD", payer.toString())
        ok("fx expense: 汇率快照", payer.rateMicro == 7_100_000L)

        val fxIn = Ledger.incomeFx("2026-12-07", 2000, "USD", 7_100_000L, 5, 2, "退款")
        ok("fx income: 平衡", Ledger.balanced(fxIn, acc2), fxIn.postings.toString())
        ok("fx income: 账户腿原币为正", fxIn.postings.first { it.accountId == 2L }.origMinor == 2000L)

        val fxTr = Ledger.transferFx("2026-12-07", 1000, "USD", 7_100_000L, acc2[2]!!, acc2[1]!!, "换汇")
        ok("fx transfer: 平衡", Ledger.balanced(fxTr, acc2), fxTr.postings.toString())
        ok("fx transfer: 本位币净资产不变", Ledger.netAssets(acc2.values, listOf(fxTr)) == 0L)
        ok(
            "fx transfer: 转出腿是原币",
            fxTr.postings.first { it.accountId == 2L }.origMinor == -1000L
        )

        // 舍入：0.01 USD × 0.5 = 0.005 CNY → HALF_UP 进位到 1 分
        ok("fx: 舍入 HALF_UP", Ledger.baseOf(1, 500_000L) == 1L)
        ok("fx: 零汇率得 0", Ledger.baseOf(1490, 0L) == 0L)
    }

    // ---- 重标历史（P1c）：把某账户的历史按汇率改成新币种
    run {
        val acc2 = accounts()
        val rate = 7_100_000L
        val exp = Ledger.expense("2026-12-01", 1490, 4, 2, "咖啡")
        val out = Ledger.relabelEntry(exp, acc2, 2, "USD", rate)
        ok("relabel: 折算后仍平衡", Ledger.balanced(out, acc2), out.postings.toString())
        ok("relabel: 科目腿按汇率放大", out.postings.first { it.accountId == 4L }.amountMinor == 10579L)
        val cashLeg = out.postings.first { it.accountId == 2L }
        ok("relabel: 账户腿标了原币", cashLeg.origMinor == -1490L && cashLeg.origCurrency == "USD", cashLeg.toString())
        ok("relabel: 汇率快照", cashLeg.rateMicro == rate)

        // 收入（两腿都为正数）
        val inc = Ledger.income("2026-12-01", 2000, 5, 2, "工资")
        val incOut = Ledger.relabelEntry(inc, acc2, 2, "USD", rate)
        ok("relabel: 收入仍平衡", Ledger.balanced(incOut, acc2), incOut.postings.toString())

        // 三腿 + 除不尽的汇率：残差必须补掉
        val multi = Entry(
            id = 9, date = "2026-12-02", memo = "拼单",
            postings = listOf(Posting(4, 1001), Posting(2, -500), Posting(1, -501))
        )
        val oddRate = 7_130_000L
        val multiOut = Ledger.relabelEntry(multi, acc2, 2, "USD", oddRate)
        ok("relabel: 三腿残差补平", Ledger.balanced(multiOut, acc2), multiOut.postings.toString())

        // 不涉及该账户的凭证原样返回
        val other = Ledger.expense("2026-12-03", 500, 4, 1, "晚饭")
        ok("relabel: 无关凭证不动", Ledger.relabelEntry(other, acc2, 2, "USD", rate) == other)
    }

    // ---- 币种清单与格式化（v13）
    run {
        val us = java.util.Locale.US
        ok("cur: CNY 符号", Currencies.symbol("CNY") == "¥")
        ok("cur: USD 符号", Currencies.symbol("USD") == "$")
        ok("cur: JPY 用 JP¥ 区分人民币", Currencies.symbol("JPY") == "JP¥")
        ok("cur: JPY 0 位小数", Currencies.decimals("JPY") == 0 && Currencies.decimals("KRW") == 0)
        ok("cur: USD 2 位小数", Currencies.decimals("USD") == 2)
        ok("cur: 认不出的 ISO 回落 CNY", Currencies.of("XYZ").iso == "CNY")
        ok("cur: 清单 9 个", Currencies.ALL.size == 9)
        // 符号 → ISO：JP¥ / HK$ / S$ / NT$ 是多字符符号，兜底成 CNY 就是把日元记成人民币
        ok(
            "cur: 符号映射到 ISO",
            Currencies.isoOfSymbol("¥") == "CNY" && Currencies.isoOfSymbol("\$") == "USD" &&
                Currencies.isoOfSymbol("JP¥") == "JPY" && Currencies.isoOfSymbol("€") == "EUR" &&
                Currencies.isoOfSymbol("£") == "GBP" && Currencies.isoOfSymbol("HK\$") == "HKD" &&
                Currencies.isoOfSymbol("S\$") == "SGD" && Currencies.isoOfSymbol("NT\$") == "TWD" &&
                Currencies.isoOfSymbol("₩") == "KRW"
        )
        ok("cur: 认不出的符号返回 null", Currencies.isoOfSymbol("XYZ") == null)
        val usd = Currencies.format(123456, "USD", us)
        ok("cur: USD 两位小数带千分位", usd.contains("1,234.56"), usd)
        val jpy = Currencies.format(123456, "JPY", us)
        ok("cur: JPY 不显示小数", !jpy.contains("."), jpy)
    }

    // ---- 快速筛选：某一天 / 只看收支（与维度同列表，语义仍是 AND）
    run {
        val dims = EntryDims(setOf(1L), setOf(10L), setOf(100L))
        val day6 = DimFilter(false, 6L, "12月6日", day = 6)
        val day7 = DimFilter(false, 7L, "12月7日", day = 7)
        val onlyExp = DimFilter(false, 1L, "只看支出", kind = FlowKind.EXPENSE)
        val onlyInc = DimFilter(false, 2L, "只看收入", kind = FlowKind.INCOME)

        ok("quick: 同一天命中", matchesFilters(listOf(day6), dims, dayOfMonth = 6))
        ok("quick: 另一天不命中", !matchesFilters(listOf(day6), dims, dayOfMonth = 7))
        ok("quick: 没给日号一律不命中", !matchesFilters(listOf(day6), dims))
        ok("quick: 只看支出命中支出", matchesFilters(listOf(onlyExp), dims, kind = FlowKind.EXPENSE))
        ok("quick: 只看支出不命中收入", !matchesFilters(listOf(onlyExp), dims, kind = FlowKind.INCOME))
        ok("quick: 转账两边都不算", !matchesFilters(listOf(onlyExp), dims, kind = null))
        ok("quick: 只看收入命中收入", matchesFilters(listOf(onlyInc), dims, kind = FlowKind.INCOME))
        ok(
            "quick: 维度 + 日 + 方向 三者 AND 全命中",
            matchesFilters(listOf(DimFilter(true, 1L, "项目A"), day6, onlyExp), dims, 6, FlowKind.EXPENSE)
        )
        ok(
            "quick: 三者缺一项即失败",
            !matchesFilters(listOf(DimFilter(true, 1L, "项目A"), day7, onlyExp), dims, 6, FlowKind.EXPENSE)
        )
        ok("quick: isDim 只认纯维度", DimFilter(true, 1L, "项目A").isDim && !day6.isDim && !onlyExp.isDim)
    }

    // ---- kindOf：凭证的收支方向
    run {
        val expOfDay = Ledger.expense("2026-12-06", 1490, 4, 1, "午饭")
        val incOfDay = Ledger.income("2026-12-06", 120000, 5, 2, "工资")
        val tr = Ledger.transfer("2026-12-06", 50000, acc[2]!!, acc[1]!!, "取现")
        ok("kindOf: 支出", kindOf(expOfDay, acc) == FlowKind.EXPENSE)
        ok("kindOf: 收入", kindOf(incOfDay, acc) == FlowKind.INCOME)
        ok("kindOf: 转账没有方向", kindOf(tr, acc) == null)
        val refund = Ledger.refund(
            expOfDay.copy(id = 2001), 500, 1, 4, "2026-12-06", income = false, memo = "退款"
        )
        ok("kindOf: 退款仍算支出（正数支出）", kindOf(refund, acc) == FlowKind.EXPENSE)
        val opening = Entry(
            id = 2002, date = "2026-12-06",
            postings = listOf(Posting(1, 10000), Posting(6, -10000))
        )
        ok("kindOf: 期初余额没有方向", kindOf(opening, acc) == null)
    }

    // ---- Sprouts 标签拆分
    run {
        ok("tags: 单值", Vouchers.splitTags("外卖") == listOf("外卖"))
        ok("tags: 空格分隔", Vouchers.splitTags("外卖 购汇") == listOf("外卖", "购汇"))
        ok("tags: 逗号与分号", Vouchers.splitTags("a,b;c") == listOf("a", "b", "c"))
        ok("tags: 全角逗号", Vouchers.splitTags("甲，乙") == listOf("甲", "乙"))
        ok("tags: 去重与去空", Vouchers.splitTags("a  a ,, b") == listOf("a", "b"))
        ok("tags: 空串", Vouchers.splitTags("  ").isEmpty())
    }
    // ---- Sprouts 账户名映射
    run {
        ok("map: Cash → 现金", Vouchers.mapSproutsAccount("Cash") == "现金")
        ok("map: WeChat → 微信", Vouchers.mapSproutsAccount("WeChat") == "微信")
        ok("map: Yu 'E Bao → 支付宝", Vouchers.mapSproutsAccount("Yu 'E Bao") == "支付宝")
        ok("map: Alipay → 支付宝", Vouchers.mapSproutsAccount("Alipay") == "支付宝")
        ok("map: ICBC 保留原始卡名", Vouchers.mapSproutsAccount("ICBC") == "ICBC")
        ok("map: CCB 保留原始卡名", Vouchers.mapSproutsAccount("CCB") == "CCB")
        ok("map: 中文名直通", Vouchers.mapSproutsAccount("微信") == "微信")
        ok("map: Home 保留原始名（家里现金，独立资产账户）", Vouchers.mapSproutsAccount("Home") == "Home")
        ok("map: 空串认不出", Vouchers.mapSproutsAccount("  ") == null)
        ok("map: ICBC Visa 人民币保留原始卡名", Vouchers.mapSproutsAccount("ICBC Visa Renminbi") == "ICBC Visa Renminbi")
        ok("map: ICBC Visa Yen 保留原始卡名", Vouchers.mapSproutsAccount("ICBC Visa Yen") == "ICBC Visa Yen")
        ok("map: Lend 保留原始名（借出款，独立资产账户）", Vouchers.mapSproutsAccount("Lend") == "Lend")
        ok("map: Bank 通用名仍落到银行卡", Vouchers.mapSproutsAccount("Bank card") == "银行卡")
    }
    // ---- CSV 解析：引号内的换行/分隔符不拆记录
    run {
        val tsv = "Type\tAmount\tNote\n" +
            "Expense\t-\u00a514.90\t\"第一行\n第二行\"\n" +
            "Income\t\u00a5100.00\tplain\n"
        val rows = Vouchers.splitRecords(tsv, '\t')
        ok("csv: header + 2 records despite the multi-line note", rows.size == 3, rows.size.toString())
        ok("csv: multi-line note kept in one cell", rows[1][2] == "第一行\n第二行", rows[1][2])
        ok("csv: following record not shifted", rows[2][1] == "\u00a5100.00", rows[2].toString())
        // 引号内的分隔符不该切列
        val one = Vouchers.splitRecords("a\t\"x\ty\"\tb", '\t')
        ok("csv: quoted separator stays in the cell", one.size == 1 && one[0].size == 3, one.toString())
        // "" 转义成 "
        val esc = Vouchers.splitRecords("\"he said \"\"hi\"\"\"", '\t')
        ok("csv: escaped quotes", esc[0][0] == "he said \"hi\"", esc[0][0])
        // CRLF
        val crlf = Vouchers.splitRecords("a\tb\r\nc\td\r\n", '\t')
        ok("csv: CRLF rows", crlf.size == 2, crlf.size.toString())
    }
    // ---- 法定节假日与调休（2026 国办发明电〔2025〕7 号）
    run {
        fun d(y: Int, m: Int, day: Int) = java.time.LocalDate.of(y, m, day)
        ok("holiday: 国庆首日", Holidays.isHoliday(d(2026, 10, 1)))
        ok("holiday: 春节中段", Holidays.isHoliday(d(2026, 2, 20)))
        ok("holiday: 普通周三不是假期", !Holidays.isHoliday(d(2026, 11, 18)))
        ok("holiday: 中秋周日是假期", Holidays.isHoliday(d(2026, 9, 27)))
        ok("makeup: 2/14 周六上班", Holidays.isMakeupWorkday(d(2026, 2, 14)))
        ok("makeup: 10/10 周六上班", Holidays.isMakeupWorkday(d(2026, 10, 10)))
        ok("workday: 普通周六不算工作日", !Holidays.isWorkday(d(2026, 11, 21)))
        ok("workday: 调休周六算工作日", Holidays.isWorkday(d(2026, 2, 14)))
        ok("workday: 法定节假日不算工作日", !Holidays.isWorkday(d(2026, 10, 5)))
        ok(
            "workday: 国庆假期顺延到 10/8",
            Holidays.nextWorkday(d(2026, 10, 1)) == d(2026, 10, 8),
            Holidays.nextWorkday(d(2026, 10, 1)).toString()
        )
        ok(
            "workday: 调休周六当天即工作日",
            Holidays.nextWorkday(d(2026, 2, 14)) == d(2026, 2, 14),
            Holidays.nextWorkday(d(2026, 2, 14)).toString()
        )
        ok(
            "workday: 普通工作日原样返回",
            Holidays.nextWorkday(d(2026, 9, 30)) == d(2026, 9, 30)
        )
        // 周期规则按工作日：跳过国庆假期
        val rule = RecurringRule(
            id = 1L, name = "x", categoryId = 1L, accountId = 2L, amountMinor = 100L,
            freq = Recurring.WEEKDAY, nextDate = "2026-09-30"
        )
        val next = Recurring.advance(rule)
        ok("recurring workday skips the national day holiday", next.nextDate == "2026-10-08", next.nextDate)
    }
    // ---- 金额按 locale 格式化（符号位置 / 千分位 / 小数点）
    ok(
        "money zh", Money.format(195753, "¥", java.util.Locale.SIMPLIFIED_CHINESE) == "¥1,957.53",
        Money.format(195753, "¥", java.util.Locale.SIMPLIFIED_CHINESE)
    )
    ok(
        "money en", Money.format(195753, "¥", java.util.Locale.ENGLISH) == "¥1,957.53",
        Money.format(195753, "¥", java.util.Locale.ENGLISH)
    )
    // 德语是符号后缀 + 不换行空格
    val de = Money.format(195753, "¥", java.util.Locale.GERMANY).replace('\u00A0', ' ')
    ok("money de suffix", de == "1.957,53 ¥", de.replace("¥", "<sym>"))
    ok(
        "money negative", Money.format(-1490, "¥", java.util.Locale.ENGLISH) == "-¥14.90",
        Money.format(-1490, "¥", java.util.Locale.ENGLISH)
    )
    ok(
        "money japan locale still 2dp", Money.format(100, "¥", java.util.Locale.JAPAN) == "¥1.00",
        Money.format(100, "¥", java.util.Locale.JAPAN)
    )
    // ---- 科目自定义排序 / 隐藏（3.55；schema 14 的 sort_order + archived 复用）
    run {
        fun cat(
            id: Long, name: String, type: AccType = AccType.EXPENSE,
            sort: Int = 0, archived: Boolean = false, group: Boolean = false
        ) = Account(
            id = id, name = name, type = type, isGroup = group,
            archived = archived, sortOrder = sort
        )

        val food = cat(1, "Food", sort = 0)
        val transport = cat(2, "Transport", sort = 1)
        val hiddenCat = cat(3, "Old", sort = 2, archived = true)
        val fresh = cat(4, "Fresh", sort = 99)
        val expGroup = cat(10, "Expense group", sort = 3, group = true)
        val salary = cat(20, "Salary", type = AccType.INCOME, sort = 0)
        val bonus = cat(21, "Bonus", type = AccType.INCOME, sort = 1, archived = true)
        val incGroup = cat(30, "Income group", type = AccType.INCOME, sort = 4, group = true)
        val pool = listOf(incGroup, bonus, expGroup, fresh, hiddenCat, salary, transport, food)

        ok(
            "category: active follows custom order and ignores hidden/group/other type",
            CategoryOrder.active(pool, AccType.EXPENSE).map { it.id } == listOf(1L, 2L, 4L),
            CategoryOrder.active(pool, AccType.EXPENSE).map { it.id }.toString()
        )
        ok(
            "category: hidden list ordered separately",
            CategoryOrder.hidden(pool, AccType.EXPENSE).map { it.id } == listOf(3L),
            CategoryOrder.hidden(pool, AccType.EXPENSE).map { it.id }.toString()
        )
        ok(
            "category: display pins groups first then active then hidden",
            CategoryOrder.display(pool).map { it.id } == listOf(10L, 1L, 2L, 4L, 3L, 30L, 20L, 21L),
            CategoryOrder.display(pool).map { it.id }.toString()
        )
        ok(
            "category: default picks first visible expense",
            CategoryOrder.defaultCategory(pool, AccType.EXPENSE) == 1L
        )
        ok(
            "category: default picks first visible income",
            CategoryOrder.defaultCategory(pool, AccType.INCOME) == 20L
        )
        ok(
            "category: picker keeps a selected hidden category at the end",
            CategoryOrder.pickerChoices(pool, AccType.EXPENSE, 3L).map { it.id } == listOf(1L, 2L, 4L, 3L),
            CategoryOrder.pickerChoices(pool, AccType.EXPENSE, 3L).map { it.id }.toString()
        )
        ok(
            "category: picker does not append another type's selected category",
            CategoryOrder.pickerChoices(pool, AccType.EXPENSE, 20L).map { it.id } == listOf(1L, 2L, 4L)
        )
        ok(
            "category: picker with zero selection is just visible",
            CategoryOrder.pickerChoices(pool, AccType.EXPENSE, 0L).map { it.id } == listOf(1L, 2L, 4L)
        )

        val moved = CategoryOrder.move(pool, AccType.EXPENSE, 1L, 1)
        ok(
            "category: move down swaps with next visible",
            moved?.active == listOf(2L, 1L, 4L) && moved.hidden == listOf(3L),
            moved?.toString() ?: "null"
        )
        ok("category: move up at top is a no-op", CategoryOrder.move(pool, AccType.EXPENSE, 1L, -1) == null)
        ok("category: move down at end is a no-op", CategoryOrder.move(pool, AccType.EXPENSE, 4L, 1) == null)
        ok("category: hidden category cannot be moved", CategoryOrder.move(pool, AccType.EXPENSE, 3L, 1) == null)
        ok("category: zero delta is a no-op", CategoryOrder.move(pool, AccType.EXPENSE, 2L, 0) == null)

        val hiddenLayout = CategoryOrder.hide(pool, AccType.EXPENSE, 4L)
        ok(
            "category: hide removes from active and appends to hidden",
            hiddenLayout?.active == listOf(1L, 2L) && hiddenLayout.hidden == listOf(3L, 4L),
            hiddenLayout?.toString() ?: "null"
        )
        val onlyOne = listOf(food, transport.copy(archived = true))
        ok(
            "category: cannot hide the last visible category",
            CategoryOrder.hide(onlyOne, AccType.EXPENSE, 1L) == null
        )
        val shownLayout = CategoryOrder.show(pool, AccType.EXPENSE, 3L)
        ok(
            "category: show appends to the end of active",
            shownLayout?.active == listOf(1L, 2L, 4L, 3L) && shownLayout.hidden.isEmpty(),
            shownLayout?.toString() ?: "null"
        )
        ok("category: showing an active category is a no-op", CategoryOrder.show(pool, AccType.EXPENSE, 1L) == null)

        val ranks = CategoryOrder.ranks(pool)
        ok(
            "category: ranks follow display order",
            ranks[10L] == 0 && ranks[1L] == 1 && ranks[2L] == 2 && ranks[4L] == 3 && ranks[3L] == 4 &&
                ranks[30L] == 5 && ranks[20L] == 6,
            ranks.toString()
        )
        ok(
            "category: sync detects a sortOrder change",
            CategoryOrder.needsSync(food, food.copy(sortOrder = 5))
        )
        ok("category: sync detects an archived change", CategoryOrder.needsSync(food, food.copy(archived = true)))
        ok("category: sync detects a name change", CategoryOrder.needsSync(food, food.copy(name = "Food 2")))
        ok("category: sync ignores identical accounts", !CategoryOrder.needsSync(food, food.copy()))
    }
    // ---- 月度预算口径（首页 hero 与桌面小组件共用）
    run {
        // 没设按科目预算：回落到旧的单一总额，已用 = 当月全部支出。
        val legacy = budgetMeter(123400L, emptyMap(), mapOf(1L to 99999L), 200000L)
        ok("budget: legacy fallback uses whole-month spending", legacy.usedMinor == 123400L, legacy.usedMinor.toString())
        ok("budget: legacy fallback uses legacy total", legacy.limitMinor == 200000L, legacy.limitMinor.toString())
        ok("budget: under limit is not over", !legacy.over && legacy.remainingMinor == 76600L)
        ok("budget: legacy ratio", legacy.ratio == 0.617f, legacy.ratio.toString())

        // 按科目预算：只统计设了预算的科目，未设预算的科目支出不把进度顶成超支。
        val perSubject = budgetMeter(
            154999L,
            mapOf(1L to 30000L, 2L to 20000L),
            mapOf(1L to 10000L, 2L to 45000L, 3L to 99999L),
            999999L
        )
        ok("budget: per-subject total sums limits", perSubject.limitMinor == 50000L, perSubject.limitMinor.toString())
        ok("budget: per-subject used ignores unbudgeted category", perSubject.usedMinor == 55000L, perSubject.usedMinor.toString())
        ok("budget: over flags only budgeted spend", perSubject.over && perSubject.remainingMinor == 5000L)
        ok("budget: ratio is clamped to 1", perSubject.ratio == 1f, perSubject.ratio.toString())
        ok("budget: expense keeps whole-month total", perSubject.expenseMinor == 154999L, perSubject.expenseMinor.toString())

        val exact = budgetMeter(30000L, mapOf(1L to 30000L), mapOf(1L to 30000L), 0L)
        ok("budget: spending exactly the limit is not over", !exact.over && exact.remainingMinor == 0L)

        val none = budgetMeter(12000L, emptyMap(), emptyMap(), 0L)
        ok("budget: unset limit means zero ratio", none.limitMinor == 0L && none.ratio == 0f)
        ok("budget: unset limit is never over", !none.over, none.over.toString())
        ok("budget: unset limit still reports expense", none.expenseMinor == 12000L)
    }
    // ---- category hierarchy / Not in budget / recurring multi-currency (3.85)
    run {
        val group = Account(100, "Expense group", AccType.EXPENSE, isGroup = true, sortOrder = 9)
        val food = Account(1, "Food", AccType.EXPENSE, parentId = 100, sortOrder = 0, legacyKey = "food")
        val dining = Account(2, "Dining", AccType.EXPENSE, parentId = 1, sortOrder = 0, legacyKey = "food")
        val groceries = Account(3, "Groceries", AccType.EXPENSE, parentId = 1, sortOrder = 1, legacyKey = "food")
        val transport = Account(4, "Transport", AccType.EXPENSE, parentId = 100, sortOrder = 1, legacyKey = "transport")
        val hiddenSub = Account(5, "Hidden sub", AccType.EXPENSE, parentId = 4, sortOrder = 0, archived = true)
        val hpool = listOf(group, food, dining, groceries, transport, hiddenSub)
        fun ids(list: List<Account>) = list.map { it.id }
        ok("category hierarchy: roots exclude children", ids(CategoryOrder.roots(hpool, AccType.EXPENSE)) == listOf(1L, 4L), ids(CategoryOrder.roots(hpool, AccType.EXPENSE)).toString())
        ok("category hierarchy: children list", ids(CategoryOrder.children(hpool, 1L)) == listOf(2L, 3L), ids(CategoryOrder.children(hpool, 1L)).toString())
        ok("category hierarchy: active is parent then children", ids(CategoryOrder.active(hpool, AccType.EXPENSE)) == listOf(1L, 2L, 3L, 4L), ids(CategoryOrder.active(hpool, AccType.EXPENSE)).toString())
        ok("category hierarchy: display nests", ids(CategoryOrder.display(hpool)) == listOf(100L, 1L, 2L, 3L, 4L, 5L), ids(CategoryOrder.display(hpool)).toString())
        ok("category hierarchy: parent move carries subtree", CategoryOrder.move(hpool, AccType.EXPENSE, 1L, 1)?.active == listOf(4L, 1L, 2L, 3L), CategoryOrder.move(hpool, AccType.EXPENSE, 1L, 1)?.active.toString())
        ok("category hierarchy: child move stays in siblings", CategoryOrder.move(hpool, AccType.EXPENSE, 2L, 1)?.active == listOf(1L, 3L, 2L, 4L), CategoryOrder.move(hpool, AccType.EXPENSE, 2L, 1)?.active.toString())
        ok("category hierarchy: child cannot jump before parent", CategoryOrder.move(hpool, AccType.EXPENSE, 2L, -1) == null)
        val parentHidden = CategoryOrder.hide(hpool, AccType.EXPENSE, 1L)
        ok("category hierarchy: hiding parent hides its subtree", parentHidden?.active == listOf(4L), parentHidden?.active.toString())
        val childHidden = CategoryOrder.hide(hpool, AccType.EXPENSE, 2L)
        ok("category hierarchy: hiding child keeps parent & sibling", childHidden?.active == listOf(1L, 3L, 4L), childHidden?.active.toString())
        val onlyFamily = hpool.filter { it.id == 1L || it.id == 2L || it.id == 3L }
        ok("category hierarchy: last visible root cannot be hidden", CategoryOrder.hide(onlyFamily, AccType.EXPENSE, 1L) == null)
        val shownSub = CategoryOrder.show(hpool, AccType.EXPENSE, 5L)
        ok("category hierarchy: showing child restores under parent", shownSub?.active == listOf(1L, 2L, 3L, 4L, 5L), shownSub?.active.toString())

        val exempt = Ledger.expense("2026-12-01", 1000L, 4L, 1L, "memo").copy(notInBudget = true)
        ok("not-in-budget: entry still balances", Ledger.validate(exempt, accounts()) == null)
        ok(
            "not-in-budget: refund inherits the flag",
            Ledger.refund(exempt, 400L, 1L, 4L, "2026-12-02", false).notInBudget
        )
        ok(
            "not-in-budget: sync compares the flag",
            Ledger.differs(exempt, exempt.copy(notInBudget = false)) &&
                !Ledger.differs(exempt, exempt.copy())
        )
        val m = budgetMeter(120000L, emptyMap(), emptyMap(), 100000L, 70000L)
        ok(
            "not-in-budget: legacy budget uses only in-budget spending",
            m.usedMinor == 70000L && m.expenseMinor == 120000L,
            "used=${m.usedMinor} expense=${m.expenseMinor}"
        )

        val usd = accounts()[1]!!.copy(id = 50L, name = "USD card", currency = "USD")
        val usdMap = accounts() + (50L to usd)
        val fxRule = RecurringRule(id = 92, name = "USD sub", categoryId = 4, accountId = 50, amountMinor = 1500, nextDate = "2026-03-01")
        val fxDue = Recurring.dueEntries(java.time.LocalDate.of(2026, 3, 5), listOf(fxRule), usdMap, "CNY") {
            if (it == "USD") 7_200_000L else 0L
        }
        ok("recurring fx: due posts one entry", fxDue.size == 1, "n=${fxDue.size}")
        val fe = fxDue.firstOrNull()?.second
        val acctLeg = fe?.postings?.firstOrNull { it.accountId == 50L }
        val expLeg = fe?.postings?.firstOrNull { it.accountId == 4L }
        ok(
            "recurring fx: account leg is USD with rate snapshot",
            acctLeg?.origCurrency == "USD" && acctLeg.origMinor == -1500L && acctLeg.rateMicro == 7_200_000L && acctLeg.amountMinor == -10800L,
            acctLeg.toString()
        )
        ok(
            "recurring fx: expense leg is base currency",
            expLeg?.amountMinor == 10800L && expLeg.origCurrency == "",
            expLeg.toString()
        )
        ok("recurring fx: entry validates", fe != null && Ledger.validate(fe, usdMap) == null)
        val noRate = Recurring.dueEntries(java.time.LocalDate.of(2026, 3, 5), listOf(fxRule), usdMap, "CNY") { 0L }
        ok("recurring fx: missing rate does not post", noRate.isEmpty(), "n=${noRate.size}")
        val cnyRule = fxRule.copy(accountId = 1L, amountMinor = 300000L)
        val cnyDue = Recurring.dueEntries(java.time.LocalDate.of(2026, 3, 5), listOf(cnyRule), accounts())
        ok("recurring fx: base-currency rule unchanged", cnyDue.size == 1 && cnyDue[0].second.postings.all { it.origCurrency == "" })
    }
    // ---- Multi-leg / split entries（3.62）
    run {
        val m = mapOf(
            1L to Account(1, "现金", AccType.ASSET),
            2L to Account(2, "银行卡", AccType.ASSET),
            8L to Account(8, "零钱", AccType.ASSET),
            9L to Account(9, "货基", AccType.ASSET),
            10L to Account(10, "美元账户", AccType.ASSET, currency = "USD"),
            3L to Account(3, "信用卡", AccType.LIABILITY, groupKey = "credit"),
            4L to Account(4, "餐饮", AccType.EXPENSE, legacyKey = "food"),
            11L to Account(11, "交通", AccType.EXPENSE, legacyKey = "transport"),
            12L to Account(12, "投资收益", AccType.INCOME, legacyKey = "invest"),
            5L to Account(5, "工资", AccType.INCOME, legacyKey = "salary"),
            13L to Account(13, "汇兑损失", AccType.EXPENSE, legacyKey = "other"),
            14L to Account(14, "汇兑收益", AccType.INCOME, legacyKey = "other"),
            6L to Account(6, "期初", AccType.EQUITY)
        )
        fun leg(id: Long, minor: Long, debit: Boolean, cur: String = "CNY", rate: Long = MICRO) =
            SplitLeg(id, minor, debit, cur, rate)

        // 工资入账同时分到多个账户：借 银行卡 6000 + 零钱 2000 / 贷 工资 8000
        val salary = listOf(leg(2, 600000, true), leg(8, 200000, true), leg(5, 800000, false))
        val sc = SplitLedger.check(salary, m, "CNY")
        ok("split: salary debits = credits", sc.ok && sc.debitMinor == 800000L && sc.creditMinor == 800000L, sc.toString())
        val salaryE = SplitLedger.buildEntry(salary, m, "CNY", "2026-12-19", "工资")!!
        ok("split: salary validates", Ledger.validate(salaryE, m) == null)
        ok("split: salary posts two asset legs", salaryE.postings.count { it.accountId in setOf(2L, 8L) } == 2)
        ok("split: salary income is full", salaryE.postings.first { it.accountId == 5L }.amountMinor == 800000L)
        ok("split: salary assets rise by gross", Ledger.flowTotal(m.values, listOf(salaryE), AccType.ASSET) == 800000L)

        // 一笔消费拆分类：借 餐饮 60 + 交通 40 / 贷 现金 100
        val splitExp = listOf(leg(4, 6000, true), leg(11, 4000, true), leg(1, 10000, false))
        val se = SplitLedger.buildEntry(splitExp, m, "CNY", "2026-12-19")!!
        ok("split: expense split balances", Ledger.balanced(se, m) && Ledger.validate(se, m) == null)
        ok("split: expense total is sum", Ledger.flowTotal(m.values, listOf(se), AccType.EXPENSE) == 10000L)
        ok("split: expense kind", kindOf(se, m) == FlowKind.EXPENSE)

        // 货基赎回带收益：借 银行卡 10200 / 贷 货基 10000 + 投资收益 200
        val redeem = listOf(leg(2, 1020000, true), leg(9, 1000000, false), leg(12, 20000, false))
        val re = SplitLedger.buildEntry(redeem, m, "CNY", "2026-12-19", "赎回")!!
        ok("split: fund redemption balances", Ledger.balanced(re, m) && Ledger.validate(re, m) == null)
        ok("split: fund redemption gain is income", Ledger.flowTotal(m.values, listOf(re), AccType.INCOME) == 20000L)
        ok("split: fund redemption keeps net assets", Ledger.netAssets(m.values, listOf(re)) == 20000L)

        // 多币种换汇带汇兑损失：借 人民币 7150 + 汇兑损失 50 / 贷 美元户 $1000 @7.2（7200）
        val fxLoss = listOf(
            leg(1, 715000, true, "CNY"),
            leg(13, 5000, true, "CNY"),
            leg(10, 100000, false, "USD", 7200000L)
        )
        val fx = SplitLedger.buildEntry(fxLoss, m, "CNY", "2026-12-19", "换汇")!!
        ok("split: fx loss balances", Ledger.balanced(fx, m) && Ledger.validate(fx, m) == null, fx.postings.toString())
        val usdPs = fx.postings.first { it.accountId == 10L }
        ok(
            "split: fx leg keeps usd original and book rate",
            usdPs.amountMinor == -720000L && usdPs.origMinor == -100000L &&
                usdPs.origCurrency == "USD" && usdPs.rateMicro == 7200000L,
            usdPs.toString()
        )
        ok("split: fx loss is expense", Ledger.flowTotal(m.values, listOf(fx), AccType.EXPENSE) == 5000L)
        ok("split: fx loss reduces net assets", Ledger.netAssets(m.values, listOf(fx)) == -5000L)

        // 换汇收益：借 人民币 7250 / 贷 美元户 $1000 @7.2 + 汇兑收益 50
        val fxGain = listOf(
            leg(1, 725000, true, "CNY"),
            leg(10, 100000, false, "USD", 7200000L),
            leg(14, 5000, false, "CNY")
        )
        val fg = SplitLedger.buildEntry(fxGain, m, "CNY", "2026-12-19")!!
        ok("split: fx gain balances", Ledger.balanced(fg, m) && Ledger.validate(fg, m) == null)
        ok("split: fx gain is income", Ledger.flowTotal(m.values, listOf(fg), AccType.INCOME) == 5000L)

        // 实时校验：腿数 / 账户 / 金额 / 汇率 / 不平
        ok("split check: too few legs", SplitLedger.check(salary.take(1), m, "CNY").problem == SplitProblem.TOO_FEW)
        ok(
            "split check: missing account",
            SplitLedger.check(salary.map { if (it.accountId == 2L) it.copy(accountId = 0L) else it }, m, "CNY").problem == SplitProblem.NO_ACCOUNT
        )
        ok(
            "split check: zero amount",
            SplitLedger.check(salary.map { if (it.accountId == 2L) it.copy(amountMinor = 0L) else it }, m, "CNY").problem == SplitProblem.ZERO_AMOUNT
        )
        ok(
            "split check: missing fx rate",
            SplitLedger.check(fxLoss.map { if (it.accountId == 10L) it.copy(rateMicro = 0L) else it }, m, "CNY").problem == SplitProblem.RATE_REQUIRED
        )
        val un = SplitLedger.check(listOf(leg(2, 600000, true), leg(8, 100000, true), leg(5, 800000, false)), m, "CNY")
        ok("split check: unbalanced diff", un.problem == SplitProblem.UNBALANCED && un.diffMinor == -100000L, un.toString())
        ok("split check: unbalanced cannot build", SplitLedger.buildEntry(salary.map { if (it.accountId == 2L) it.copy(amountMinor = 700000L) else it }, m, "CNY", "2026-12-19") == null)

        // 已有凭证 → 草稿：保留方向、原币与汇率
        val round = SplitLedger.fromEntry(fx, m, "CNY")
        ok("split fromEntry: preserves leg count", round.size == 3)
        ok(
            "split fromEntry: credit usd keeps debit flag false",
            round.first { it.accountId == 10L }.let { !it.debit && it.amountMinor == 100000L && it.currency == "USD" && it.rateMicro == 7200000L },
            round.toString()
        )
        ok("split fromEntry: rebuilds identical postings", SplitLedger.buildEntry(round, m, "CNY", fx.date, fx.memo)?.postings == fx.postings)
        ok("split fromEntry: salary roundtrip balances", SplitLedger.check(SplitLedger.fromEntry(salaryE, m, "CNY"), m, "CNY").ok)

        // 单腿 vs 多腿可逆判定：用单腿工厂重建并比较 postings
        val plainExpense = Ledger.expense("2026-12-19", 10000, 4, 1, "x")
        val simpleExp = SplitLedger.simpleDraft(plainExpense, m, "CNY")
        ok(
            "split simpleDraft: plain expense is single-leg",
            simpleExp != null && !simpleExp.transfer && !simpleExp.income &&
                simpleExp.categoryId == 4L && simpleExp.accountId == 1L && simpleExp.amountMinor == 10000L,
            simpleExp.toString()
        )
        ok("split simpleDraft: split expense is not single-leg", !SplitLedger.isSimple(se, m, "CNY"))
        ok("split simpleDraft: salary is not single-leg", !SplitLedger.isSimple(salaryE, m, "CNY"))
        val fxSimple = Ledger.expenseFx("2026-12-19", 1200, "USD", 6703761L, 4, 10, "午饭")
        val sd = SplitLedger.simpleDraft(fxSimple, m, "CNY")
        ok(
            "split simpleDraft: fx expense restores original amount + rate",
            sd != null && !sd.transfer && sd.accountId == 10L && sd.amountMinor == 1200L && sd.rateMicro == 6703761L,
            sd.toString()
        )
        // 2 腿但两腿都是费用科目 → 不是单腿
        val twoExp = Ledger.expense("2026-12-19", 1000, 4, 11, "x")
        ok("split simpleDraft: two expense legs not single-leg", !SplitLedger.isSimple(twoExp, m, "CNY"))
        // 转账、外币转账仍可回单腿
        val tr = Ledger.transfer("2026-12-19", 5000, m[2]!!, m[1]!!, "取现")
        ok("split simpleDraft: plain transfer stays single-leg", SplitLedger.simpleDraft(tr, m, "CNY")?.transfer == true)
        val trFx = Ledger.transferFx("2026-12-19", 10000, "USD", 7000000L, m[10]!!, m[1]!!, "换汇")
        ok("split simpleDraft: fx transfer stays single-leg", SplitLedger.simpleDraft(trFx, m, "CNY")?.let { it.transfer && it.accountId == 10L && it.amountMinor == 10000L } == true)

        // ---- Stats 新图数据（3.63）
        val cardExpense = SplitLedger.buildEntry(
            listOf(leg(4, 1000, true), leg(3, 1000, false)), m, "CNY", "2026-12-19", "刷卡"
        )!!
        ok("states: credit-card expense balances", Ledger.validate(cardExpense, m) == null)
        val flows = StatsCharts.expenseFlows(listOf(se, salaryE, re, fx, cardExpense), m)
        ok("stats flows: only pure expense vouchers", flows.size == 3, flows.toString())
        ok(
            "stats flows: split expense gives two category links",
            flows.any { it.sourceId == 1L && it.targetId == 4L && it.amountMinor == 6000L } &&
                flows.any { it.sourceId == 1L && it.targetId == 11L && it.amountMinor == 4000L }
        )
        ok(
            "stats flows: credit card funds the category",
            flows.any { it.sourceId == 3L && it.targetId == 4L && it.amountMinor == 1000L }
        )
        ok(
            "stats flows: salary / fund gain / fx loss excluded",
            StatsCharts.expenseFlows(listOf(salaryE, re, fx), m).isEmpty()
        )
        // 多来源 / 多目标：按腿顺序贪心配对，来源与目标总数精确守恒
        val mixed = SplitLedger.buildEntry(
            listOf(
                leg(4, 7000, true), leg(11, 3000, true),
                leg(1, 6000, false), leg(2, 4000, false)
            ),
            m, "CNY", "2026-12-19"
        )!!
        val mixedFlows = StatsCharts.expenseFlows(listOf(mixed), m)
        ok(
            "stats flows: multi-source allocation conserves totals",
            mixedFlows.sumOf { it.amountMinor } == 10000L &&
                mixedFlows.any { it.sourceId == 1L && it.targetId == 4L && it.amountMinor == 6000L } &&
                mixedFlows.any { it.sourceId == 2L && it.targetId == 4L && it.amountMinor == 1000L } &&
                mixedFlows.any { it.sourceId == 2L && it.targetId == 11L && it.amountMinor == 3000L },
            mixedFlows.toString()
        )
        val slices = StatsCharts.expenseSlices(listOf(se, re, fx, cardExpense), m)
        ok(
            "stats slices: expenses by leaf account",
            slices.map { it.accountId to it.amountMinor }.toSet() ==
                setOf(4L to 7000L, 11L to 4000L, 13L to 5000L),
            slices.toString()
        )
        val heat = StatsCharts.expenseHeat(listOf(se, re, fx, cardExpense), m)
        val sat = 5 // 2026-12-19 is Saturday, Monday = 0
        ok("stats heat: cells land on Saturday", heat.all { it.weekday == sat }, heat.toString())
        ok(
            "stats heat: same totals as slices",
            heat.sumOf { it.amountMinor } == 16000L &&
                heat.any { it.accountId == 4L && it.amountMinor == 7000L }
        )
        val byDow = StatsCharts.expenseByWeekday(listOf(se, re, fx, cardExpense), m)
        ok("stats weekday: Saturday total", byDow[sat] == 16000L && byDow.sum() == 16000L, byDow.joinToString())
    }
    // ---- M3 Expressive motion springs（3.57）
    run {
        ok(
            "spring: expressive spatial tokens (ζ / k / settle ms)",
            M3ESpring.expressiveFastSpatial == SpringSpec(0.6f, 800f, 350L) &&
                M3ESpring.expressiveDefaultSpatial == SpringSpec(0.8f, 380f, 500L) &&
                M3ESpring.expressiveSlowSpatial == SpringSpec(0.8f, 200f, 650L)
        )
        ok(
            "spring: effects tokens are critically damped",
            M3ESpring.expressiveFastEffects.damping == 1f &&
                M3ESpring.expressiveDefaultEffects.damping == 1f &&
                M3ESpring.expressiveSlowEffects.damping == 1f &&
                M3ESpring.expressiveFastEffects.settleMs == 150L &&
                M3ESpring.expressiveDefaultEffects.settleMs == 200L &&
                M3ESpring.expressiveSlowEffects.settleMs == 300L
        )
        ok(
            "spring: standard scheme tokens",
            M3ESpring.standardFastSpatial == SpringSpec(0.9f, 1400f, 350L) &&
                M3ESpring.standardDefaultSpatial == SpringSpec(0.9f, 700f, 500L) &&
                M3ESpring.standardSlowSpatial == SpringSpec(0.9f, 300f, 750L)
        )

        val fast = SpringCurves.of(M3ESpring.expressiveFastSpatial)
        val def = SpringCurves.of(M3ESpring.expressiveDefaultSpatial)
        val effects = SpringCurves.of(M3ESpring.expressiveDefaultEffects)
        ok("spring: starts at 0 and ends at 1", fast.at(0f) == 0f && fast.at(1f) == 1f && effects.at(1f) == 1f)
        ok("spring: expressive fast spatial overshoots", fast.peak() > 1.05f, "peak=${fast.peak()}")
        ok(
            "spring: default spatial overshoots less than fast",
            def.peak() > 1.005f && def.peak() < fast.peak(),
            "fast=${fast.peak()} default=${def.peak()}"
        )
        ok(
            "spring: standard spatial is quieter than expressive fast",
            SpringCurves.of(M3ESpring.standardFastSpatial).peak() < fast.peak()
        )
        ok("spring: effects never overshoot", effects.peak() <= 1.0001f, "peak=${effects.peak()}")
        ok("spring: effects progress at half is substantial", effects.at(0.5f) > 0.8f, effects.at(0.5f).toString())
        ok("spring: fast spatial settles near 1 before end", fast.at(0.99f) in 0.98f..1.02f, fast.at(0.99f).toString())
        ok("spring: effects settles near 1 before end", effects.at(0.99f) in 0.98f..1.01f, effects.at(0.99f).toString())
        ok("spring: monotonic mid-flight for fast spatial before overshoot", fast.at(0.1f) > 0f && fast.at(0.2f) > fast.at(0.1f))
        ok("spring: curve lookup cached by spec", SpringCurves.of(M3ESpring.expressiveFastSpatial) === fast)
    }
    // ---- account groups (3.84 / schema 15) ----
    run {
        ok(
            "account groups: fixed order",
            AccountGroups.ordered == listOf("cash", "debit", "credit", "online", "receivable", "payable", "other"),
            AccountGroups.ordered.toString()
        )
        ok("account groups: blank -> other", AccountGroups.normalize("") == "other")
        ok("account groups: unknown -> other", AccountGroups.normalize("savings-old") == "other")
        ok("account groups: known kept", AccountGroups.normalize("debit") == "debit" && AccountGroups.rank("debit") == 1)
        val base = Account(1, "Test bank", AccType.ASSET)
        val debit = base.copy(groupKey = "debit")
        ok("account groups: sync sees group change", CategoryOrder.needsSync(base, debit))
        ok("account groups: sync treats '' and 'other' equal", !CategoryOrder.needsSync(base, base.copy(groupKey = "other")))
        ok("account groups: default is ungrouped", base.groupKey == "")
    }

    // ---- Credit card account model (schema 18) ----
    run {
        val cc = Account(30, "Credit card", AccType.LIABILITY, groupKey = AccountGroups.CREDIT)
        val staleCc = cc.copy(type = AccType.ASSET)
        val cash = Account(31, "Cash", AccType.ASSET, groupKey = AccountGroups.CASH)
        val food = Account(32, "Food", AccType.EXPENSE, legacyKey = "food")
        val salary = Account(33, "Salary", AccType.INCOME, legacyKey = "salary")
        val opening = Account(34, "Opening", AccType.EQUITY)
        val m = listOf(cc, cash, food, salary, opening).associateBy { it.id }

        ok(
            "credit card: group fixes ledger direction even if legacy type is ASSET",
            staleCc.isCreditCard && staleCc.ledgerType == AccType.LIABILITY && staleCc.balanceSign == -1L &&
                AccountGroups.canonicalType(AccType.ASSET, AccountGroups.CREDIT) == AccType.LIABILITY
        )
        ok(
            "credit card: sync sees type correction",
            CategoryOrder.needsSync(cc, staleCc)
        )
        val staleBundleAccount = MAccount(
            "00000000000000000000000000000001", name = "Credit card", type = AccType.ASSET,
            groupKey = AccountGroups.CREDIT
        )
        ok(
            "credit card: bundle validation uses effective credit-normal sign",
            staleBundleAccount.balanceSign == -1L && staleBundleAccount.ledgerType == AccType.LIABILITY
        )
        ok(
            "credit card: old JSON snapshots are rejected rather than misread",
            Ledger.MIN_COMPAT == Ledger.SCHEMA
        )
        ok(
            "credit card: overpayment is an asset",
            cc.statementType(-50_000L) == AccType.ASSET && cc.statementAmount(-50_000L) == 50_000L
        )
        ok(
            "credit card: owed balance is a liability",
            cc.statementType(20_000L) == AccType.LIABILITY && cc.statementAmount(20_000L) == 20_000L
        )

        val openCash = Ledger.opening("2026-12-01", cash.id, AccType.ASSET, 100_000L, opening.id)!!
        val openCard = Ledger.opening("2026-12-01", cc.id, cc.ledgerType, -50_000L, opening.id)!!
        val initial = listOf(openCash, openCard)
        val initialBal = Ledger.balances(initial)
        val initialTotals = Ledger.statementTotals(m.values, initialBal)
        ok(
            "credit card: opening overpayment is asset not negative liability",
            initialBal[cc.id] == -50_000L && initialTotals.assets == 150_000L &&
                initialTotals.liabilities == 0L && Ledger.netAssets(m.values, initial) == 150_000L,
            "totals=$initialTotals"
        )

        val spend1 = Ledger.expense(
            "2026-12-02", 10_000L, food.id, cc.id, "lunch", accountType = cc.ledgerType
        )
        ok(
            "credit card: expense increases owed balance",
            spend1.postings.first { it.accountId == cc.id }.amountMinor == 10_000L &&
                Ledger.validate(spend1, m) == null && Ledger.balanced(spend1, m),
            spend1.postings.toString()
        )
        val afterSpend1 = initial + spend1
        val bal1 = Ledger.balances(afterSpend1)
        val totals1 = Ledger.statementTotals(m.values, bal1)
        ok(
            "credit card: spending overpayment reduces assets and net assets",
            bal1[cc.id] == -40_000L && totals1.assets == 140_000L && totals1.liabilities == 0L &&
                Ledger.netAssets(m.values, afterSpend1) == 140_000L,
            "bal=${bal1[cc.id]} totals=$totals1"
        )
        ok(
            "credit card: report totals reclassify the overpayment",
            Ledger.typeTotal(m.values, bal1, AccType.ASSET) == 140_000L &&
                Ledger.typeTotal(m.values, bal1, AccType.LIABILITY) == 0L &&
                Ledger.typeTotal(m.values, bal1, AccType.EXPENSE) == 10_000L
        )

        // 继续消费 600：先耗尽剩余 400 溢缴，再形成 200 欠款。过零点不应翻转分录方向。
        val spend2 = Ledger.expense(
            "2026-12-03", 60_000L, food.id, cc.id, "laptop", accountType = cc.ledgerType
        )
        val afterSpend2 = afterSpend1 + spend2
        val bal2 = Ledger.balances(afterSpend2)
        val totals2 = Ledger.statementTotals(m.values, bal2)
        val (debit2, credit2) = Ledger.trialBalance(m.values, afterSpend2)
        ok(
            "credit card: spending through zero ends as a liability",
            bal2[cc.id] == 20_000L && totals2.assets == 100_000L && totals2.liabilities == 20_000L &&
                Ledger.netAssets(m.values, afterSpend2) == 80_000L,
            "bal=${bal2[cc.id]} totals=$totals2"
        )
        ok(
            "credit card: crossing zero keeps trial balance and accounting equation",
            debit2 == credit2 && Ledger.netAssets(m.values, afterSpend2) ==
                Ledger.typeTotal(m.values, bal2, AccType.EQUITY) +
                Ledger.typeTotal(m.values, bal2, AccType.INCOME) -
                Ledger.typeTotal(m.values, bal2, AccType.EXPENSE),
            "debit=$debit2 credit=$credit2"
        )

        val income = Ledger.income(
            "2026-12-04", 5_000L, salary.id, cc.id, "statement credit", accountType = cc.ledgerType
        )
        ok(
            "credit card: income / statement credit reduces the owed balance",
            income.postings.first { it.accountId == cc.id }.amountMinor == -5_000L &&
                Ledger.validate(income, m) == null
        )
        val afterIncome = afterSpend2 + income
        ok(
            "credit card: statement credit lowers liabilities and raises net assets",
            Ledger.balances(afterIncome)[cc.id] == 15_000L &&
                Ledger.netAssets(m.values, afterIncome) == 85_000L
        )

        val refund = Ledger.refund(
            spend1, 4_000L, cc.id, food.id, "2026-12-05", false, accountType = cc.ledgerType
        )
        ok(
            "credit card: expense refund reverses the liability direction",
            refund.postings.first { it.accountId == cc.id }.amountMinor == -4_000L &&
                Ledger.validate(refund, m) == null &&
                Ledger.balances(afterIncome + refund)[cc.id] == 11_000L
        )

        val fx = Ledger.expenseFx(
            "2026-12-06", 1_000L, "USD", 7_000_000L, food.id, cc.id, "coffee",
            accountType = cc.ledgerType
        )
        val fxLeg = fx.postings.first { it.accountId == cc.id }
        ok(
            "credit card: fx expense carries positive credit-balance and original-currency amounts",
            fxLeg.amountMinor == 7_000L && fxLeg.origMinor == 1_000L &&
                Ledger.validate(fx, m) == null,
            fxLeg.toString()
        )

        val fee = Ledger.fee(
            spend1, 500L, food.id, cc.id, "2026-12-06", payAccountType = cc.ledgerType
        )
        ok(
            "credit card: fee increases the owed balance",
            fee.postings.first { it.accountId == cc.id }.amountMinor == 500L &&
                Ledger.validate(fee, m) == null
        )

        val fxIncome = Ledger.incomeFx(
            "2026-12-06", 2_000L, "USD", 7_000_000L, salary.id, cc.id, "cashback",
            accountType = cc.ledgerType
        )
        val fxIncomeLeg = fxIncome.postings.first { it.accountId == cc.id }
        ok(
            "credit card: fx income reduces owed in both base and original currency",
            fxIncomeLeg.amountMinor == -14_000L && fxIncomeLeg.origMinor == -2_000L &&
                Ledger.validate(fxIncome, m) == null,
            fxIncomeLeg.toString()
        )

        val rule = RecurringRule(
            id = 90, name = "Subscription", categoryId = food.id, accountId = cc.id,
            amountMinor = 3_000L, dayOfMonth = 1, nextDate = "2026-12-01"
        )
        val due = Recurring.dueEntries(java.time.LocalDate.of(2026, 12, 31), listOf(rule), m)
        ok(
            "credit card: recurring expense increases owed and validates",
            due.size == 1 && due[0].second.postings.first { it.accountId == cc.id }.amountMinor == 3_000L &&
                Ledger.validate(due[0].second, m) == null
        )

        // 旧 schema 17 中 credit 组可能存的是 ASSET 型：消费记在资产方向（信用卡腿为负）。
        // v18 迁移把该腿取反后，在新信用方向下必须重新平衡。
        val legacyCharge = Entry(
            id = 901, date = "2026-12-06",
            postings = listOf(Posting(food.id, 10_000L), Posting(cc.id, -10_000L))
        )
        val migratedCharge = legacyCharge.copy(postings = legacyCharge.postings.map {
            if (it.accountId == cc.id) it.copy(amountMinor = -it.amountMinor, origMinor = -it.origMinor) else it
        })
        ok(
            "credit card migration: legacy ASSET-direction postings become credit-direction",
            !Ledger.balanced(legacyCharge, m) && Ledger.balanced(migratedCharge, m) &&
                Ledger.validate(migratedCharge, m) == null &&
                Ledger.balances(listOf(openCard, migratedCharge))[cc.id] == -40_000L
        )

        val simple = SplitLedger.simpleDraft(spend1, m, "CNY")
        ok(
            "credit card: canonical card expense stays a single-leg draft",
            simple != null && !simple.transfer && !simple.income &&
                simple.accountId == cc.id && simple.amountMinor == 10_000L,
            simple.toString()
        )

        val flows = StatsCharts.expenseFlows(listOf(spend1), m)
        ok(
            "credit card: stats treats card charge as funding the category",
            flows.any { it.sourceId == cc.id && it.targetId == food.id && it.amountMinor == 10_000L },
            flows.toString()
        )

        val index = Vouchers.accountIndex(m.values) { it.name }
        val expenseRows = Vouchers.rowsOf(spend1, m, label = { it.name })
        val expenseBack = Vouchers.entryOf(expenseRows, index, base = "CNY")
        ok(
            "credit card CSV: expense is a negative payment row",
            expenseRows.size == 1 && expenseRows[0].type == "expense" &&
                expenseRows[0].amountMinor == -10_000L && expenseRows[0].account == "Credit card",
            expenseRows.toString()
        )
        ok(
            "credit card CSV: expense round-trips to canonical posting sign",
            expenseBack != null &&
                expenseBack.postings.first { it.accountId == cc.id }.amountMinor == 10_000L &&
                Ledger.validate(expenseBack, m) == null,
            expenseBack?.postings?.toString() ?: "null"
        )

        val repay = Ledger.transfer("2026-12-07", 5_000L, cash, cc)
        val transferRows = Vouchers.rowsOf(repay, m, label = { it.name })
        val transferBack = Vouchers.entryOf(transferRows, index, base = "CNY")
        ok(
            "credit card CSV: asset-to-card repayment is a positive transfer",
            transferRows.size == 1 && transferRows[0].type == "transfer" &&
                transferRows[0].amountMinor == 5_000L && transferRows[0].baseMinor == 5_000L &&
                transferRows[0].payAccount == "Cash" && transferRows[0].receivable == "Credit card",
            transferRows.toString()
        )
        ok(
            "credit card CSV: transfer round-trips and stays balanced",
            transferBack != null && Ledger.validate(transferBack, m) == null &&
                transferBack.postings.first { it.accountId == cc.id }.amountMinor == -5_000L,
            transferBack?.postings?.toString() ?: "null"
        )
    }

    // ---- WebDAV URL normalization + missing-parent first sync (schema 18 work) ----
    run {
        fun d(raw: String): String? = DavEndpoint.normalize(raw)
        val file = "https://dav.jianguoyun.com/dav/kioku/kioku-ledger.json"
        ok(
            "dav: configured bundle file URL stays unchanged",
            d("  $file  ") == file
        )
        ok(
            "dav: folder URLs get the default bundle filename",
            d("https://dav.jianguoyun.com/dav/") == "https://dav.jianguoyun.com/dav/kioku-ledger.json" &&
                d("https://example.com/dav") == "https://example.com/dav/kioku-ledger.json" &&
                d("dav.jianguoyun.com/dav/kioku/") == "https://dav.jianguoyun.com/dav/kioku/kioku-ledger.json"
        )
        ok("dav: blank or non-http URLs are rejected", d("   ") == null && d("ftp://host/file.json") == null)

        // 本地假 WebDAV：GET / PUT 在父目录不存在时都返回 409（坚果云的行为），
        // 验证先 GET 409 → PUT → MKCOL → 重试 PUT → GET 回读整条链路。
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        val root = java.nio.file.Files.createTempDirectory("kioku-dav-test").toFile()
        val mkcolSeen = java.util.Collections.synchronizedList(ArrayList<String>())
        val putCount = java.util.concurrent.atomic.AtomicInteger(0)
        server.createContext("/dav/") { ex ->
            val rel = ex.requestURI.path.removePrefix("/dav/")
            val f = java.io.File(root, rel)
            when (ex.requestMethod) {
                "GET" -> {
                    if (f.isFile) {
                        val data = f.readBytes()
                        ex.responseHeaders.add("Content-Type", "application/json")
                        ex.sendResponseHeaders(200, data.size.toLong())
                        ex.responseBody.use { it.write(data) }
                    } else {
                        ex.sendResponseHeaders(409, -1)
                    }
                }
                "PUT" -> {
                    val data = ex.requestBody.use { it.readBytes() }
                    putCount.incrementAndGet()
                    if (f.parentFile?.isDirectory == true) {
                        f.writeBytes(data)
                        ex.sendResponseHeaders(201, -1)
                    } else {
                        ex.sendResponseHeaders(409, -1)
                    }
                }
                "MKCOL" -> {
                    mkcolSeen.add(rel)
                    f.mkdirs()
                    ex.sendResponseHeaders(201, -1)
                }
                else -> ex.sendResponseHeaders(405, -1)
            }
            ex.close()
        }
        val pool = java.util.concurrent.Executors.newCachedThreadPool()
        server.executor = pool
        server.start()
        try {
            val port = server.address.port
            val url = "http://127.0.0.1:$port/dav/kioku/kioku-ledger.json"
            ok("dav: GET 409 for a missing nested file is treated as absent", WebDav.fetch(url, "u", "p") == null)
            val payload = "{\"schema\":18,\"ok\":true}".toByteArray()
            val uploaded = WebDav.upload(url, "u", "p", payload)
            ok(
                "dav: first upload creates missing folders with MKCOL and retries PUT",
                uploaded && putCount.get() == 2 && mkcolSeen.contains("kioku/"),
                "putCount=${putCount.get()} mkcol=$mkcolSeen"
            )
            val back = WebDav.fetch(url, "u", "p")
            ok("dav: uploaded bundle reads back", back != null && back.toByteArray().contentEquals(payload), back ?: "null")
        } finally {
            server.stop(0)
            pool.shutdownNow()
            root.deleteRecursively()
        }
    }

    // ---- Android back priority ----
    run {
        fun decide(
            sheet: Boolean = false,
            transforming: Boolean = false,
            editor: Boolean = false,
            page: Int = 0,
            split: Boolean = false,
            fromSimple: Boolean = false,
            keypad: Boolean = false,
            pane: Boolean = false,
            selected: Boolean = false
        ) = BackPolicy.decide(
            sheetActive = sheet, transforming = transforming, editorOpen = editor, page = page,
            draftSplit = split, splitFromSimple = fromSimple, keypadShown = keypad,
            secondaryPaneOpen = pane, homeHasSelection = selected
        )
        val secondary = setOf(4, 6, 7, 8, 9, 10, 11, 12, 13)

        ok(
            "back: bottom sheet is always the first layer",
            decide(sheet = true, transforming = true, editor = true, keypad = true) == BackAction.DISMISS_SHEET
        )
        ok("back: running editor transform is consumed, not an exit", decide(transforming = true, editor = true) == BackAction.WAIT_TRANSITION)
        ok(
            "back: editor keypad hides before leaving the form",
            decide(editor = true, keypad = true) == BackAction.HIDE_KEYPAD &&
                decide(editor = true, keypad = false) == BackAction.CLOSE_EDITOR
        )
        ok(
            "back: split entered from simple steps back to original single form, direct complex split closes",
            decide(editor = true, split = true, fromSimple = true) == BackAction.EDITOR_TO_SINGLE &&
                decide(editor = true, split = true, fromSimple = false) == BackAction.CLOSE_EDITOR
        )
        ok(
            "back: wide secondary pane closes before home selection",
            decide(editor = false, page = 0, pane = true, selected = true) == BackAction.CLOSE_SECONDARY_PANE
        )
        ok("back: wide home selection clears before app exit", decide(selected = true) == BackAction.CLEAR_HOME_SELECTION)
        ok(
            "back: top-level tabs return home, secondary pages return their origin",
            decide(page = 1) == BackAction.NAVIGATE_BACK && decide(page = 2) == BackAction.NAVIGATE_BACK &&
                decide(page = 5) == BackAction.NAVIGATE_BACK &&
                BackPolicy.backDestination(10, 0, secondary) == 0 &&
                BackPolicy.backDestination(4, 2, secondary) == 2 &&
                BackPolicy.backDestination(11, 1, secondary) == 1 &&
                BackPolicy.backDestination(12, 2, secondary) == 2
        )
        ok(
            "back: invalid secondary origin falls back home, never self-loops",
            BackPolicy.backDestination(10, 10, secondary) == 0 &&
                BackPolicy.backDestination(4, -1, secondary) == 0 &&
                BackPolicy.backDestination(4, 7, secondary) == 0
        )
        ok("back: root home asks host to finish", decide() == BackAction.FINISH)
    }

    // ---- locale resolution (explicit preference + system language) ----
    run {
        ok(
            "locale: explicit preference wins",
            resolveLanguage("es", "en") == "es" && resolveLanguage("zh", "es") == "zh" &&
                resolveLanguage("la", "ja") == "la"
        )
        ok(
            "locale: follow-system maps zh / ja / es, falls back to English",
            resolveLanguage(null, "zh") == "zh" && resolveLanguage(null, "zh-Hans") == "zh" &&
                resolveLanguage(null, "ja") == "ja" && resolveLanguage(null, "es") == "es" &&
                resolveLanguage(null, "es-MX") == "es" && resolveLanguage(null, "de") == "en" &&
                resolveLanguage(null, "en") == "en"
        )
    }

    // ---- dimension search: pinyin / romaji / typo / no-match ranking ----
    run {
        val zhFile = java.io.File("app/src/main/assets/dim_zh.tsv")
        val jaFile = java.io.File("app/src/main/assets/dim_ja.tsv")
        if (!zhFile.isFile || !jaFile.isFile) {
            ok("search: reading tables present", false, "run from repo root; missing assets/dim_*.tsv")
        } else {
            val tables = ReadingTables.parse(zhFile.readText(), jaFile.readText())
            ok("search: zh table loaded", tables.zh.size > 7900, "n=${tables.zh.size}")
            ok("search: ja table loaded", tables.ja.size > 3000, "n=${tables.ja.size}")
            ok("search: 重 has polyphonic readings", tables.zh['重']?.readings?.contains("chong") == true, tables.zh['重']?.readings.toString())
            val eng = DimSearchEngine(tables)
            val zhNames = mutableListOf(
                "马鞍山市人民医院", "马鞍山市公共交通集团有限责任公司", "青岛云裳羽衣物联科技有限公司",
                "共享单车", "慈善", "外卖", "阿里云", "重庆小面", "重复测试"
            )
            val jaNames = mutableListOf("学校", "東京", "橋", "食べ放題", "ハンバーガー", "ラーメン")
            val all = zhNames + jaNames + listOf("AI", "trip")
            val prep = eng.prepare(all)
            fun top(q: String): String = eng.rank(q, prep).firstOrNull()?.let { all[it.index] } ?: "<none>"
            ok("search: pinyin full", top("maanshan").startsWith("马鞍山市"), top("maanshan"))
            ok("search: pinyin initials", top("mass").startsWith("马鞍山市"), top("mass"))
            ok("search: pinyin partial typo", top("mashan").startsWith("马鞍山市"), top("mashan"))
            ok("search: pinyin polyphone", top("chongqing") == "重庆小面", top("chongqing"))
            ok("search: pinyin initials 2", top("qdys") == "青岛云裳羽衣物联科技有限公司", top("qdys"))
            ok("search: pinyin typo qingdao", top("qingdap") == "青岛云裳羽衣物联科技有限公司", top("qingdap"))
            ok("search: direct hanzi", top("医院") == "马鞍山市人民医院", top("医院"))
            ok("search: latin exact", top("ai") == "AI", top("ai"))
            ok("search: latin prefix", top("tri") == "trip", top("tri"))
            ok("search: ja gakkou", top("gakkou") == "学校", top("gakkou"))
            ok("search: ja gakkoo typo", top("gakkoo") == "学校", top("gakkoo"))
            ok("search: ja toukyou", top("toukyou") == "東京", top("toukyou"))
            ok("search: ja tokyo", top("tokyo") == "東京", top("tokyo"))
            ok("search: ja hashi", top("hashi") == "橋", top("hashi"))
            ok("search: ja kyou", top("kyou") == "橋", top("kyou"))
            ok("search: ja tabehoudai", top("tabehoudai") == "食べ放題", top("tabehoudai"))
            ok("search: ja hanbaagaa", top("hanbaagaa") == "ハンバーガー", top("hanbaagaa"))
            ok("search: ja raamen", top("raamen") == "ラーメン", top("raamen"))
            ok("search: ja shoku", top("shoku") == "食べ放題", top("shoku"))
            ok("search: ja direct kana", top("ハンバーガー") == "ハンバーガー", top("ハンバーガー"))
            ok("search: kana romaji sokuon", KanaRomaji.toRomaji("がっこう") == "gakkou", KanaRomaji.toRomaji("がっこう"))
            ok("search: normalizeJa", DimSearchEngine.normalizeJa("gakkou") == "kakko", DimSearchEngine.normalizeJa("gakkou"))
            val noMatch = eng.rank("zzzzzz", prep)
            ok("search: no-match keeps all names", noMatch.size == all.size, "n=${noMatch.size}")
            ok("search: no-match sorted by similarity", noMatch.zipWithNext().all { it.first.distance <= it.second.distance }, noMatch.take(3).map { it.distance }.toString())
            ok("search: no-match has no exact", noMatch.none { it.exact })
            ok("search: no-match has no good match", noMatch.none { it.good }, noMatch.take(3).map { it.distance }.toString())
            ok("search: zzzz is not a good match", eng.rank("zzzz", prep).none { it.good })
            val empty = eng.rank("  ", prep)
            ok("search: empty query keeps original order", empty.map { it.index } == all.indices.toList())
        }
    }
    // ---- 备注搜索 / 备注筛选（3.87）
    run {
        val e = Ledger.expense("2026-12-01", 1234L, 4L, 1L, "Lunch with 张三 at Café").copy(
            discountNote = "Full-width ＡＢＣ 满100减10"
        )
        val refunds = listOf("包装破损，部分退款", "Lunch with 张三 at Café", "  ")
        val fields = NoteSearch.fields(e, refunds).map { it.second }
        ok(
            "note search: fields include note / discount / unique refunds",
            NoteSearch.fields(e, refunds).map { it.first } ==
                listOf(NoteSearch.Field.NOTE, NoteSearch.Field.DISCOUNT, NoteSearch.Field.REFUND),
            NoteSearch.fields(e, refunds).map { it.first }.toString()
        )
        ok(
            "note search: parse splits whitespace and quoted phrase",
            NoteSearch.parse("  café   \"mock tail\"  ") == listOf("café", "mock tail"),
            NoteSearch.parse("  café   \"mock tail\"  ").toString()
        )
        ok(
            "note search: curly quotes",
            NoteSearch.parse("“mock tail” 破损") == listOf("mock tail", "破损"),
            NoteSearch.parse("“mock tail” 破损").toString()
        )
        ok("note search: case + full-width fold", NoteSearch.matches(fields, "ＣＡＦÉ"), "fields=$fields")
        ok("note search: AND across note + refund", NoteSearch.matches(fields, "café 破损"), "fields=$fields")
        ok("note search: AND missing term fails", !NoteSearch.matches(fields, "café 不存在"))
        ok("note search: quoted phrase", NoteSearch.matches(fields, "\"with 张三\""))
        ok("note search: phrase order matters", !NoteSearch.matches(fields, "\"张三 with\""))
        ok("note search: full-width query in discount note", NoteSearch.matches(fields, "abc 满100"))
        val primaryOnly = NoteSearch.find(e, refunds, "café")
        ok(
            "note search: duplicate refund note hidden",
            primaryOnly?.map { it.field } == listOf(NoteSearch.Field.NOTE),
            primaryOnly?.map { it.field }.toString()
        )
        val discountHit = NoteSearch.find(e, refunds, "满100")
        ok(
            "note search: discount field hit",
            discountHit?.map { it.field } == listOf(NoteSearch.Field.DISCOUNT),
            discountHit?.map { it.field }.toString()
        )
        val refundHit = NoteSearch.find(e, refunds, "破损")
        ok(
            "note search: refund field hit",
            refundHit?.map { it.field } == listOf(NoteSearch.Field.REFUND),
            refundHit?.map { it.field }.toString()
        )
        val both = NoteSearch.find(e, refunds, "café 破损")
        ok(
            "note search: hit spans note + refund",
            both?.map { it.field } == listOf(NoteSearch.Field.NOTE, NoteSearch.Field.REFUND),
            both?.map { it.field }.toString()
        )
        val r = NoteSearch.ranges("Ｃａｆé CAFÉ", listOf("café"))
        ok(
            "note search: ranges map back to original (length-preserving)",
            r.size == 2 && r.all { it.last - it.first + 1 == 4 },
            r.toString()
        )
        val sn = NoteSearch.snippet(
            "很长很长很长很长很长很长的前缀咖啡后续也很长很长很长很长很长", listOf("咖啡"), 20
        )
        ok(
            "note search: snippet contains match with ellipsis",
            sn.text.startsWith("…") && sn.text.contains("咖啡") && sn.ranges.isNotEmpty(),
            "${sn.text} ${sn.ranges}"
        )
        ok(
            "note search: snippet highlight maps to match",
            sn.ranges.all { sn.text.substring(it.first, it.last + 1) == "咖啡" },
            sn.ranges.toString()
        )
        ok("note search: no term -> no hit", NoteSearch.find(e, refunds, "zzzzz") == null)
        ok("note search: empty query -> no hit", NoteSearch.find(e, refunds, "  ") == null)

        // DimFilter 的备注分支（纯匹配）
        val nf = DimFilter(false, 0L, "Note · x", note = "café 破损")
        ok("filter: note filter matches noteFields", matchesFilters(listOf(nf), EntryDims(), noteFields = fields))
        ok("filter: note filter respects AND", !matchesFilters(listOf(nf), EntryDims(), noteFields = listOf("café only")))
        ok("filter: note filter without fields fails", !matchesFilters(listOf(nf), EntryDims()))
        ok("filter: note is dim-like for calendar", nf.isDim)
        ok("filter: note + kind is not dim", !nf.copy(kind = FlowKind.EXPENSE).isDim)
    }
    // ---- SearchPage 结构化条件（3.89）
    run {
        val accounts = mapOf(
            1L to Account(1, "Cash", AccType.ASSET),
            2L to Account(2, "Card", AccType.ASSET),
            3L to Account(3, "Food", AccType.EXPENSE, legacyKey = "food"),
            4L to Account(4, "Dining", AccType.EXPENSE, parentId = 3, legacyKey = "food"),
            5L to Account(5, "Salary", AccType.INCOME),
            6L to Account(6, "Opening", AccType.EQUITY)
        )
        val exp = Ledger.expense("2026-12-15", 1234L, 4L, 1L, "lunch")
        val exp2 = Ledger.expense("2026-11-05", 2000L, 3L, 2L, "old")
        val inc = Ledger.income("2026-12-01", 300000L, 5L, 1L, "pay")
        val tr = Ledger.transfer("2026-12-10", 5000L, accounts[1]!!, accounts[2]!!, "move")
        val op = Ledger.opening("2026-12-01", 1L, AccType.ASSET, 10000L, 6L, "start")!!

        ok("search facts: expense kind", SearchFacts.entryKind(exp, accounts) == SearchFacts.KIND_EXPENSE)
        ok("search facts: income kind", SearchFacts.entryKind(inc, accounts) == SearchFacts.KIND_INCOME)
        ok("search facts: transfer kind", SearchFacts.entryKind(tr, accounts) == SearchFacts.KIND_TRANSFER)
        ok("search facts: opening kind", SearchFacts.entryKind(op, accounts) == SearchFacts.KIND_OPENING)
        ok("search facts: expense amount", SearchFacts.amountMinor(exp, accounts) == 1234L)
        ok("search facts: income amount", SearchFacts.amountMinor(inc, accounts) == 300000L)
        ok("search facts: transfer amount", SearchFacts.amountMinor(tr, accounts) == 5000L)
        ok("search facts: opening amount", SearchFacts.amountMinor(op, accounts) == 10000L)
        ok(
            "search facts: child category adds parent root",
            SearchFacts.categoryIds(exp, accounts) == setOf(3L, 4L),
            SearchFacts.categoryIds(exp, accounts).toString()
        )
        ok("search facts: parent category matches child", SearchFacts.categoryIds(exp, accounts).contains(3L))
        ok("search facts: transfer has no category", SearchFacts.categoryIds(tr, accounts).isEmpty())

        val dateF = DimFilter(false, 0L, "Date", fromDate = "2026-12-01", toDate = "2026-12-15")
        ok("filter: date range hits start/end", matchesFilters(listOf(dateF), EntryDims(), date = "2026-12-01") &&
            matchesFilters(listOf(dateF), EntryDims(), date = "2026-12-15"))
        ok("filter: date range excludes outside", !matchesFilters(listOf(dateF), EntryDims(), date = "2026-11-30") &&
            !matchesFilters(listOf(dateF), EntryDims(), date = "2026-12-16"))
        ok("filter: date range needs date", !matchesFilters(listOf(dateF), EntryDims()))
        val openDate = DimFilter(false, 0L, "Date", fromDate = "2026-12-10")
        ok("filter: open-ended date range", matchesFilters(listOf(openDate), EntryDims(), date = "2027-01-01"))

        val accF = DimFilter(false, 1L, "Account", isAccount = true)
        ok("filter: account condition", matchesFilters(listOf(accF), EntryDims(), accountIds = setOf(1L, 2L)) &&
            !matchesFilters(listOf(accF), EntryDims(), accountIds = setOf(2L)))
        val catF = DimFilter(false, 3L, "Category", isCategory = true)
        ok("filter: category condition (parent includes child)", matchesFilters(
            listOf(catF), EntryDims(), categoryIds = SearchFacts.categoryIds(exp, accounts)
        ))
        ok("filter: category condition excludes other", !matchesFilters(
            listOf(catF), EntryDims(), categoryIds = SearchFacts.categoryIds(inc, accounts)
        ))
        val amtF = DimFilter(false, 0L, "Amount", amountMinMinor = 1000L, amountMaxMinor = 1500L)
        ok("filter: amount range inclusive", matchesFilters(listOf(amtF), EntryDims(), amountMinor = 1000L) &&
            matchesFilters(listOf(amtF), EntryDims(), amountMinor = 1500L))
        ok("filter: amount range excludes outside", !matchesFilters(listOf(amtF), EntryDims(), amountMinor = 999L) &&
            !matchesFilters(listOf(amtF), EntryDims(), amountMinor = 1501L))
        val openAmt = DimFilter(false, 0L, "Amount", amountMinMinor = 1500L)
        ok("filter: open-ended amount range", matchesFilters(listOf(openAmt), EntryDims(), amountMinor = 9999L))

        val trF = DimFilter(false, 0L, "Type", entryKind = SearchFacts.KIND_TRANSFER)
        ok("filter: type transfer", matchesFilters(listOf(trF), EntryDims(), entryKind = SearchFacts.entryKind(tr, accounts)) &&
            !matchesFilters(listOf(trF), EntryDims(), entryKind = SearchFacts.entryKind(exp, accounts)))
        ok("filter: structural conditions are dim-like", dateF.isDim && accF.isDim && catF.isDim && amtF.isDim && trF.isDim)
    }
    // ---- Stats 下钻匹配（3.91）
    run {
        val accounts = mapOf(
            1L to Account(1, "Cash", AccType.ASSET),
            2L to Account(2, "Card", AccType.ASSET),
            3L to Account(3, "Food", AccType.EXPENSE, legacyKey = "food"),
            4L to Account(4, "Dining", AccType.EXPENSE, parentId = 3, legacyKey = "food"),
            5L to Account(5, "Transport", AccType.EXPENSE, legacyKey = "transport"),
            6L to Account(6, "Salary", AccType.INCOME)
        )
        val food = Ledger.expense("2026-12-01", 1000L, 3L, 1L, "lunch").copy(id = 101)
        val dining = Ledger.expense("2026-12-02", 2000L, 4L, 2L, "dinner").copy(id = 102)
        val transport = Ledger.expense("2026-12-01", 3000L, 5L, 1L, "bus").copy(id = 103)
        val split = Entry(
            104, "2026-12-03", "split", postings = listOf(
                Posting(3L, 400L), Posting(5L, 600L), Posting(1L, -1000L)
            )
        )
        val entries = listOf(food, dining, transport, split)

        ok("drill: all expenses", StatsDrillMatch.all(entries) == listOf(101L, 102L, 103L, 104L))
        ok("drill: category legacyKey includes subcategory + split leg",
            StatsDrillMatch.byCategoryKey(entries, accounts, "food") == listOf(101L, 102L, 104L))
        ok("drill: category excludes other keys",
            StatsDrillMatch.byCategoryKey(entries, accounts, "transport") == listOf(103L, 104L))
        ok("drill: expense account leaf",
            StatsDrillMatch.byExpenseAccounts(entries, accounts, setOf(5L)) == listOf(103L, 104L))
        ok("drill: parent/child accounts aggregate",
            StatsDrillMatch.byExpenseAccounts(entries, accounts, setOf(3L, 4L)) == listOf(101L, 102L, 104L))
        ok("drill: weekday Tuesday", StatsDrillMatch.byWeekday(entries, 1) == listOf(101L, 103L))
        ok("drill: weekday Sunday is empty", StatsDrillMatch.byWeekday(entries, 6).isEmpty())
        ok("drill: flow Cash→Food", StatsDrillMatch.byFlow(entries, accounts, setOf(1L), setOf(3L)) == listOf(101L, 104L))
        ok("drill: flow Card→Food", StatsDrillMatch.byFlow(entries, accounts, setOf(2L), setOf(4L)) == listOf(102L))
        ok("drill: flow Cash→Transport", StatsDrillMatch.byFlow(entries, accounts, setOf(1L), setOf(5L)) == listOf(103L, 104L))
        ok("drill: flow source node (any target)", StatsDrillMatch.byFlow(entries, accounts, setOf(1L), emptySet()) == listOf(101L, 103L, 104L))
        ok("drill: flow target node (any source)", StatsDrillMatch.byFlow(entries, accounts, emptySet(), setOf(3L, 4L)) == listOf(101L, 102L, 104L))
        ok("drill: week bucket range inclusive",
            StatsDrillMatch.inDateRange(entries, java.time.LocalDate.of(2026, 12, 1), java.time.LocalDate.of(2026, 12, 2)) == listOf(101L, 102L, 103L))
        ok("drill: distinct ids", StatsDrillMatch.distinct(listOf(1L, 2L, 1L)) == listOf(1L, 2L))
    }
    // ---- Kioku CSV 包（3.92 / schema 17）：无损往返 / 校验
    run {
        fun u(n: Int): String = n.toString(16).padStart(32, '0')
        val accA = u(1); val accB = u(2); val cat = u(3); val entry1 = u(10); val entry2 = u(11)
        val p1 = u(101); val p2 = u(102); val p3 = u(103); val p4 = u(104)
        val tag1 = u(201); val proj = u(301); val merch = u(401); val hist = u(501)
        val no = "\n含 \"引号\", 逗号和换行"
        val bundle = MBundle(
            bookName = "Sample, Book", baseCurrency = "CNY", exportedAt = 123456L, appVersion = "3.92",
            accounts = listOf(
                MAccount(accA, name = "Cash", type = AccType.ASSET, currency = "CNY"),
                MAccount(accB, name = "Food", type = AccType.EXPENSE, currency = "CNY"),
                MAccount(cat, name = "ICBC Visa", type = AccType.ASSET, currency = "USD", channel = "bank")
            ),
            entries = listOf(
                MEntry(entry1, "2026-12-21", "12:34", "lunch$no", discountMinor = 50, discountNote = "券",
                    updatedAt = 111L),
                MEntry(entry2, "2026-12-21", "12:35", "refund", refundOfUid = entry1, baseCurrency = "USD", updatedAt = 222L)
            ),
            postings = listOf(
                MPosting(p1, entry1, 1, accB, 1000, projectUid = proj, merchantUid = merch),
                MPosting(p2, entry1, 2, accA, -1000),
                MPosting(p3, entry2, 1, accB, -300),
                MPosting(p4, entry2, 2, accA, 300, origMinor = 45, origCurrency = "USD", rateMicro = 6_666_667)
            ),
            tags = listOf(MTag(tag1, "trip")),
            entryTags = listOf(entry1 to tag1), postingTags = listOf(p1 to tag1),
            projects = listOf(MProject(proj, "Project")), merchants = listOf(MMerchant(merch, "Shop")),
            budgets = listOf(MBudget(u(601), accB, "2026-12", 5000)),
            rules = listOf(MRule(u(701), "rent", accB, accA, 1000, nextDate = "2027-01-01")),
            rates = listOf(MRate("USD", 6_666_667, 1L)), rateHistory = listOf(MRateHistory(hist, "USD", 6_666_667, 5L, "manual")),
            settings = mapOf("legacy_budget" to "0")
        )
        val z = KiokuBundle.write(bundle)
        val back = KiokuBundle.read(z)
        ok("bundle: roundtrip zip", back.entries.size == 2 && back.postings.size == 4 && back.accounts.size == 3)
        ok("bundle: keeps multiline note", back.entries.first { it.uid == entry1 }.memo == "lunch$no")
        ok("bundle: keeps tags/links/fx", back.entryTags == listOf(entry1 to tag1) &&
            back.entries.first { it.uid == entry2 }.refundOfUid == entry1 &&
            back.postings.first { it.uid == p4 }.origCurrency == "USD")
        ok("bundle: settings/rates/history", back.settings["legacy_budget"] == "0" &&
            back.rates.single().rateMicro == 6_666_667L && back.rateHistory.single().uid == hist)
        val stable = KiokuBundle.write(back).contentEquals(z)
        ok("bundle: write→read→write byte stable", stable)
        fun bad(msg: String, edit: (MBundle) -> MBundle) {
            val b = edit(bundle); val bytes = KiokuBundle.write(b)
            val err = runCatching { KiokuBundle.read(bytes) }.exceptionOrNull()
            ok("bundle rejects $msg", err is KiokuBundle.BundleException)
        }
        bad("dangling posting account") { it.copy(postings = it.postings.mapIndexed { i, p -> if (i == 0) p.copy(accountUid = u(999)) else p }) }
        bad("unbalanced entry") { it.copy(postings = it.postings.mapIndexed { i, p -> if (i == 0) p.copy(amountMinor = 999) else p }) }
        bad("duplicate uid") { it.copy(tags = it.tags + MTag(tag1, "dup")) }
        bad("dangling tag ref") { it.copy(entryTags = listOf(entry1 to u(888))) }
    }
    // ---- 外观设置（3.94）：偏好解析 / 预设 / 深色 / AMOLED 规则
    run {
        ok("appearance: default color mode system",
            ColorMode.of(null) == ColorMode.SYSTEM && ColorMode.of("bogus") == ColorMode.SYSTEM)
        ok("appearance: color modes roundtrip", ColorMode.entries.all { ColorMode.of(it.key) == it })
        ok("appearance: default theme kioku",
            ThemePreset.of(null) == ThemePreset.DEFAULT && ThemePreset.DEFAULT.id == "kioku")
        ok("appearance: seven unique presets",
            ThemePreset.entries.size == 7 &&
                ThemePreset.entries.map { it.id }.toSet().size == 7 &&
                ThemePreset.of("sakura") == ThemePreset.SAKURA)
        ok("appearance: dynamic needs support and pref",
            AppearanceRules.dynamicActive(true, true) &&
                !AppearanceRules.dynamicActive(false, true) &&
                !AppearanceRules.dynamicActive(true, false))
        ok("appearance: color mode resolution",
            AppearanceRules.darkFor(ColorMode.SYSTEM, true) &&
                !AppearanceRules.darkFor(ColorMode.SYSTEM, false) &&
                !AppearanceRules.darkFor(ColorMode.LIGHT, true) &&
                AppearanceRules.darkFor(ColorMode.DARK, false))
        ok("appearance: amoled dark only",
            AppearanceRules.amoledFor(true, true) &&
                !AppearanceRules.amoledFor(true, false) &&
                !AppearanceRules.amoledFor(false, true))
        fun unsigned(c: Int): Long = c.toLong() and 0xFFFFFFFFL
        ok("appearance: amoled surfaces black to layered",
            AmoledColors.SURFACE == 0xFF000000.toInt() &&
                AmoledColors.CONTAINER_LOWEST == 0xFF000000.toInt() &&
                unsigned(AmoledColors.CONTAINER_LOW) > 0 &&
                unsigned(AmoledColors.CONTAINER_LOW) < unsigned(AmoledColors.CONTAINER_HIGH) &&
                unsigned(AmoledColors.CONTAINER_HIGH) < unsigned(AmoledColors.CONTAINER_HIGHEST))
    }
    // ---- experimental offline AI bill import (pure parser / prompt / validation) ----
    run {
        val ctx = AiContext(
            baseCurrency = "CNY", currencyDecimals = 2,
            expenseCategories = listOf(
                AiItem(4, "餐饮", "Food"), AiItem(8, "其他", "Other"),
                AiItem(9, "咖啡", "Food · Coffee")
            ),
            incomeCategories = listOf(AiItem(5, "工资", "Salary"), AiItem(12, "其他", "Other")),
            accounts = listOf(
                AiAccountItem(1, "现金", "Cash", "cash", "Cash"),
                AiAccountItem(2, "银行卡", "Debit card", "debit", "Debit card"),
                AiAccountItem(3, "信用卡", "Credit card", "credit", "Credit card")
            ),
            projects = listOf(AiItem(20, "项目A", "Project A")),
            merchants = listOf(AiItem(30, "便利店", "Corner Store")),
            tags = listOf(AiItem(40, "午餐", "Lunch"))
        )
        fun parsed(raw: String, c: AiContext = ctx, ex: List<AiExistingRecord> = emptyList()) =
            (AiImport.parse(raw, c, ex) as? AiParseResult.Success)?.envelope
        fun failure(raw: String, c: AiContext = ctx): AiParseResult.Failure? =
            AiImport.parse(raw, c) as? AiParseResult.Failure
        fun recJson(i: Int, type: String = "expense", amount: String = "18.00",
                    category: String? = "Food", account: String? = "Cash",
                    date: String? = "2026-12-24", extra: String = ""): String {
            val fields = ArrayList<String>()
            fields.add("\"type\":\"$type\"")
            fields.add("\"amount\":\"$amount\"")
            if (category != null) fields.add("\"category\":\"$category\"")
            if (account != null) fields.add("\"account\":\"$account\"")
            if (date != null) fields.add("\"date\":\"$date\"")
            if (extra.isNotEmpty()) fields.add(extra)
            return "{" + fields.joinToString(",") + "}"
        }
        fun envelope(vararg recs: String, expected: String? = null, source: String = "alipay"): String =
            "{\"schema_version\":1,\"source\":\"$source\"," +
                (if (expected != null) "\"expected_total\":\"$expected\"," else "") +
                "\"records\":[" + recs.joinToString(",") + "]}"

        // prompt builder
        val promptDefault = AiPrompt.build(ctx)
        ok(
            "ai prompt: protocol + default context (categories/accounts only)",
            promptDefault.contains("账单结构化提取器") &&
                promptDefault.contains("schema_version") &&
                promptDefault.contains("支出科目 (expense category): Food、Other、Food · Coffee") &&
                promptDefault.contains("收入科目 (income category): Salary、Other") &&
                promptDefault.contains("账户列表 (account): Cash、Debit card、Credit card") &&
                promptDefault.contains("项目列表 (project): 未提供列表，无法确定时填 null") &&
                promptDefault.contains("常用商户 (merchant): 未提供列表，无法确定时填 null") &&
                promptDefault.contains("本位币: CNY")
        )
        val promptAll = AiPrompt.build(
            ctx, AiPromptSelection(projects = true, tags = true, merchants = true)
        )
        ok(
            "ai prompt: opt-in projects/tags/merchants are injected",
            promptAll.contains("项目列表 (project): Project A") &&
                promptAll.contains("标签列表 (tags): Lunch") &&
                promptAll.contains("常用商户 (merchant): Corner Store")
        )
        val dupCtx = ctx.copy(
            accounts = listOf(
                AiAccountItem(1, "现金", "Cash", "cash", "Cash"),
                AiAccountItem(21, "备用金", "Cash", "other", "Other")
            )
        )
        val promptDup = AiPrompt.build(dupCtx)
        ok(
            "ai prompt: duplicate account names carry group prefix",
            promptDup.contains("账户列表 (account): Cash / Cash、Other / Cash")
        )

        // extraction: fences + surrounding prose + braces inside strings
        val fenced = """
            Here is the result:
            ```json
            {
              "schema_version": 1,
              "source": "alipay",
              "expected_total": "18.00",
              "records": [
                {"type":"expense","amount":"18.00","category":"Food","account":"Cash","date":"2026-12-24",
                 "time":"12:30","project":"Project A","merchant":"Corner Store","tags":["Lunch","unknown"],
                 "not_in_budget":true,"discount":{"amount":"4.00","note":"promo"},"note":"  sandwich {x}  "}
              ]
            }
            ```
            Thanks!
        """.trimIndent()
        val env = parsed(fenced)
        val r0 = env?.records?.firstOrNull()
        ok(
            "ai parse: fenced JSON with prose is extracted",
            env != null && env.source == "alipay" && env.expectedTotalMinor == 1800L &&
                env.records.size == 1 && env.expectedMismatch.not()
        )
        ok(
            "ai parse: valid expense maps all fields",
            r0 != null && r0.valid && r0.kind == AiKind.EXPENSE && r0.amountMinor == 1800L &&
                r0.date?.toString() == "2026-12-24" && r0.time == "12:30" &&
                r0.categoryId == 4L && r0.accountId == 1L && r0.projectId == 20L &&
                r0.merchantId == 30L && r0.tagIds == listOf(40L) && r0.notInBudget &&
                r0.discountMinor == 400L && r0.discountNote == "promo" && r0.note == "sandwich {x}"
        )
        ok(
            "ai parse: unknown tag is ignored, not rejected",
            r0 != null && r0.ignored.any { it.field == "tags" && it.value == "unknown" }
        )
        ok(
            "ai parse: empty / non-JSON inputs fail cleanly",
            failure("  ")?.code == AiParseCode.EMPTY &&
                failure("这只是一段普通文字，不是 JSON。")?.code == AiParseCode.NO_JSON &&
                failure("```json\n{\"schema_version\":1,}\n```")?.code == AiParseCode.NO_JSON
        )

        // schema / envelope gates
        ok(
            "ai parse: missing/unsupported schema_version is a batch error",
            failure("{\"records\":[]}")?.code == AiParseCode.SCHEMA_MISSING &&
                failure("{\"schema_version\":\"1\",\"records\":[]}")?.code == AiParseCode.SCHEMA_UNSUPPORTED &&
                failure("{\"schema_version\":2,\"records\":[]}")?.let {
                    it.code == AiParseCode.SCHEMA_UNSUPPORTED && it.detail == "2"
                } == true
        )
        ok(
            "ai parse: records shape errors are rejected",
            failure("{\"schema_version\":1}")?.code == AiParseCode.RECORDS_MISSING &&
                failure("{\"schema_version\":1,\"records\":{}}")?.code == AiParseCode.RECORDS_NOT_ARRAY &&
                failure("{\"schema_version\":1,\"records\":[]}")?.code == AiParseCode.RECORDS_EMPTY
        )

        // per-record required validation; a bad row must not reject the batch
        val mixed = envelope(
            recJson(0, amount = "10.00"),
            recJson(1, type = "income", amount = "120.00", category = "Salary", account = "Debit card"),
            recJson(2, type = "transfer", amount = "500.00", category = null, account = null,
                extra = "\"from_account\":\"Debit card\",\"to_account\":\"Cash\""),
            recJson(3, amount = "12.00", account = null, date = null),
            "{\"type\":\"expense\",\"amount\":\"5.00\",\"category\":\"Food\",\"account\":\"Cash\",\"date\":\"2026-12-24\"}"
        )
        val mixedEnv = parsed(mixed)
        val bad = mixedEnv?.records?.getOrNull(3)
        ok(
            "ai parse: one bad row leaves other four valid",
            mixedEnv != null && mixedEnv.validCount == 4 && mixedEnv.rejectedCount == 1 &&
                mixedEnv.records[3].reasons.any { it.code == AiIssueCode.MISSING && it.field == "account" } &&
                mixedEnv.records[3].reasons.any { it.code == AiIssueCode.MISSING && it.field == "date" }
        )
        ok(
            "ai parse: rejected row keeps its legal fields for manual prefill",
            bad != null && bad.amountMinor == 1200L && bad.categoryId == 4L &&
                bad.date == null && bad.accountId == null && bad.kind == AiKind.EXPENSE
        )
        ok(
            "ai parse: expense with income category is rejected",
            parsed(envelope(recJson(0, category = "Salary")))?.records?.firstOrNull()?.let {
                !it.valid && it.reasons.any { x -> x.code == AiIssueCode.UNMATCHED && x.field == "category" }
            } == true
        )
        ok(
            "ai parse: unknown account is rejected, missing date is not defaulted",
            parsed(envelope(recJson(0, account = "Imaginary")))?.records?.firstOrNull()?.let {
                !it.valid && it.reasons.any { x -> x.code == AiIssueCode.UNMATCHED && x.field == "account" }
            } == true &&
                parsed(envelope(recJson(0, date = "2026-02-30")))?.records?.firstOrNull()?.let {
                    !it.valid && it.reasons.any { x -> x.code == AiIssueCode.INVALID && x.field == "date" } &&
                        it.date == null
                } == true
        )
        val dupAccCtx = ctx.copy(accounts = dupCtx.accounts)
        ok(
            "ai parse: duplicate account requires Group / Name; same transfer accounts rejected",
            parsed(envelope(recJson(0, account = "Cash")), dupAccCtx)?.records?.firstOrNull()?.let {
                !it.valid && it.reasons.any { x -> x.code == AiIssueCode.AMBIGUOUS && x.field == "account" }
            } == true &&
                parsed(envelope(recJson(0, account = "Other / Cash")), dupAccCtx)?.records?.firstOrNull()?.let {
                    it.valid && it.accountId == 21L
                } == true &&
                parsed(envelope(recJson(0, type = "transfer", category = null, account = null,
                    extra = "\"from_account\":\"Cash\",\"to_account\":\"Cash\"")))?.records?.firstOrNull()?.let {
                    !it.valid && it.reasons.any { x -> x.code == AiIssueCode.SAME_ACCOUNTS }
                } == true
        )

        // amount precision / numeric JSON / discount / optional fields
        ok(
            "ai parse: decimal precision and JSON number amounts",
            AiImport.parseMajor("18", 2) == 1800L && AiImport.parseMajor("18.0", 2) == 1800L &&
                AiImport.parseMajor("18.001", 2) == null && AiImport.parseMajor("100", 0) == 100L &&
                AiImport.parseMajor("100.0", 0) == 100L && AiImport.parseMajor("0.01", 0) == null &&
                AiImport.parseMajor("abc", 2) == null
        )
        val numeric = parsed(
            "{\"schema_version\":1,\"records\":[{\"type\":\"expense\",\"amount\":18.5,\"category\":\"Food\",\"account\":\"Cash\",\"date\":\"2026-12-24\"}]}"
        )
        ok("ai parse: JSON number amount accepted", numeric?.records?.firstOrNull()?.amountMinor == 1850L)
        val badAmounts = envelope(
            recJson(0, amount = "0"), recJson(1, amount = "-1"), recJson(2, amount = "18.001"),
            recJson(3, amount = "abc")
        )
        ok(
            "ai parse: amount must be >0 and fit base-currency precision",
            parsed(badAmounts)?.records?.all { !it.valid && it.reasons.any { x -> x.field == "amount" } } == true
        )
        val badDiscounts = envelope(
            recJson(0, extra = "\"discount\":{\"amount\":\"0\",\"note\":\"zero\"}"),
            recJson(1, extra = "\"discount\":{\"amount\":\"-1\"}"),
            recJson(2, extra = "\"discount\":{\"amount\":\"oops\"}"),
            recJson(3, extra = "\"discount\":\"not-an-object\"")
        )
        ok(
            "ai parse: invalid discounts are ignored without rejecting rows",
            parsed(badDiscounts)?.records?.let { rs ->
                rs.size == 4 && rs.all { it.valid && it.discountMinor == 0L } &&
                    rs.all { r -> r.ignored.any { it.field == "discount" } }
            } == true
        )
        val ignored = parsed(
            envelope(recJson(0,
                extra = "\"time\":\"25:61\",\"project\":\"Nope\",\"merchant\":\"Nope\",\"tags\":[\"Nope\"]," +
                    "\"not_in_budget\":\"true\",\"discount\":{\"amount\":\"0\"},\"note\":12"))
        )?.records?.firstOrNull()
        ok(
            "ai parse: bad optional fields are ignored; legal fields stay valid",
            ignored != null && ignored.valid && ignored.time.isEmpty() && ignored.projectId == null &&
                ignored.merchantId == null && ignored.tagIds.isEmpty() && !ignored.notInBudget &&
                ignored.discountMinor == 0L && ignored.note.isEmpty() &&
                listOf("time", "project", "merchant", "tags", "not_in_budget", "discount", "note")
                    .all { f -> ignored.ignored.any { it.field == f } }
        )

        // expected_total is a non-blocking warning
        ok(
            "ai parse: expected_total mismatch is a warning, not a rejection",
            parsed(envelope(recJson(0, amount = "18.00"), recJson(1, amount = "26.99"), expected = "45.00"))?.let {
                it.expectedMismatch && it.validCount == 2 && it.totalMinor == 4499L
            } == true &&
                parsed(envelope(recJson(0, amount = "18.00"), expected = "18.00"))?.expectedMismatch == false
        )

        // suspicious duplicates against local vouchers
        val local = accounts()
        val existing = AiImport.existingRecords(
            Ledger.visible(listOf(
                Ledger.expense("2026-12-24", 1800, 4, 1, "existing expense"),
                Ledger.income("2026-12-23", 12000, 5, 2, "existing income"),
                Ledger.transfer("2026-12-22", 50000, local[2]!!, local[1]!!, "from Debit card to Cash")
            )),
            local
        )
        val dupEnv = parsed(
            envelope(
                recJson(0, amount = "18.00", date = "2026-12-24"),
                recJson(1, amount = "18.00", account = "Debit card", date = "2026-12-24"),
                recJson(2, type = "income", amount = "120.00", category = "Salary", account = "Debit card", date = "2026-12-23"),
                recJson(3, type = "transfer", amount = "500.00", category = null, account = null,
                    date = "2026-12-22", extra = "\"from_account\":\"Debit card\",\"to_account\":\"Cash\""),
                recJson(4, type = "transfer", amount = "500.00", category = null, account = null,
                    date = "2026-12-22", extra = "\"from_account\":\"Cash\",\"to_account\":\"Debit card\"")
            ),
            c = AiContext("CNY", 2, listOf(AiItem(4, "餐饮", "Food")), listOf(AiItem(5, "工资", "Salary")),
                listOf(
                    AiAccountItem(1, "现金", "Cash", "cash", "Cash"),
                    AiAccountItem(2, "银行卡", "Debit card", "debit", "Debit card")
                ), emptyList(), emptyList(), emptyList()),
            ex = existing
        )
        ok(
            "ai parse: suspected duplicate badge follows date/type/amount/account or from-account",
            dupEnv?.records?.map { it.suspectedDuplicate } == listOf(true, false, true, true, false)
        )

        // pure time normalizer used by UI too
        ok(
            "ai parse: time accepts strict 24h HH:mm only",
            AiImport.normalizeTime("00:00") == "00:00" && AiImport.normalizeTime("23:59") == "23:59" &&
                AiImport.normalizeTime("24:00") == null && AiImport.normalizeTime("9:30") == null
        )
    }

    println("\n$passed passed, $failed failed")
    if (failed > 0) throw IllegalStateException("$failed assertion(s) failed")
}
