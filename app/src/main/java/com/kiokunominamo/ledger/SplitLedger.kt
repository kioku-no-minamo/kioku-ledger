package com.kiokunominamo.ledger

import java.util.Locale

/**
 * 多腿凭证（拆分分录）的纯逻辑：不依赖 Android，便于 JVM 单测。
 *
 * 术语与 [Posting] 一致：一条腿的 [SplitLeg.amountMinor] 是**该腿币种**下的正金额（magnitude），
 * 方向由 [SplitLeg.debit] 决定；真正落库时按账户正常方向转成带符号的 `Posting.amountMinor`：
 *
 *   借（debit）：  sign = +1
 *   贷（credit）： sign = -1
 *   Posting.amountMinor = baseMinor × 账户.balanceSign × sign
 *
 * 这样借方正数加、贷方负数加，且 `Ledger.balanced` 的 Σ sign(type)·amount == 0 等价于
 * 「借方合计 == 贷方合计」。外币腿的 `amountMinor` 按 `rateMicro` 折本位币后再参与平衡。
 */
data class SplitLeg(
    val accountId: Long = 0L,
    /** 该腿币种下的金额（minor，始终 ≥ 0）；本币腿即本位币分。 */
    val amountMinor: Long = 0L,
    val debit: Boolean = true,
    /** 该腿显式币种（ISO）。本币腿 = baseCurrency；外币腿 = 原币 ISO。空 = 跟随账户币种。 */
    val currency: String = "",
    /** 1 原币 = rateMicro / 1e6 本位币；本币腿忽略。 */
    val rateMicro: Long = MICRO
)

enum class SplitProblem {
    OK, TOO_FEW, NO_ACCOUNT, BAD_ACCOUNT, ZERO_AMOUNT, RATE_REQUIRED, UNBALANCED
}

data class SplitCheck(
    val problem: SplitProblem,
    val debitMinor: Long,
    val creditMinor: Long
) {
    val ok: Boolean get() = problem == SplitProblem.OK
    val diffMinor: Long get() = debitMinor - creditMinor
}

/**
 * 能无损回填到「单腿」表单的凭证参数。仅当按它重建出的 postings 与原凭证逐项一致时才返回。
 * `amountMinor` 是单腿表单 hero 输入框的口径（账户币种，minor）。
 */
data class SimpleDraft(
    val income: Boolean,
    val transfer: Boolean,
    val categoryId: Long,
    val accountId: Long,
    val toAccountId: Long,
    val amountMinor: Long,
    val rateMicro: Long
)

object SplitLedger {

    private fun up(s: String): String = s.trim().uppercase(Locale.ROOT)

    /** 腿的币种：显式 currency 优先，其次账户币种，兜底本位币。 */
    fun currencyOf(leg: SplitLeg, a: Account?, base: String): String {
        val explicit = up(leg.currency)
        if (explicit.isNotEmpty()) return explicit
        val accCur = up(a?.currency ?: "")
        return if (accCur.isNotEmpty()) accCur else up(base)
    }

    fun isForeign(leg: SplitLeg, a: Account?, base: String): Boolean =
        currencyOf(leg, a, base) != up(base)

    /** 这一腿的本位币金额（正数）；缺汇率 / 币种非法时返回 null。 */
    fun baseMinor(leg: SplitLeg, a: Account, base: String): Long? {
        if (leg.amountMinor <= 0L) return null
        val cur = currencyOf(leg, a, base)
        if (cur == up(base)) return leg.amountMinor
        if (leg.rateMicro <= 0L) return null
        return Ledger.baseOf(leg.amountMinor, leg.rateMicro)
    }

    /**
     * 一条腿 → Posting。账户缺失 / 组合科目 / 金额 ≤ 0 / 外币缺汇率时返回 null。
     * 维度只应挂在损益腿（费用 / 收入）上；由 [buildEntry] 决定是否传入。
     */
    fun posting(
        leg: SplitLeg,
        a: Account,
        base: String,
        projectId: Long? = null,
        merchantId: Long? = null
    ): Posting? {
        if (leg.accountId != a.id || a.isGroup || leg.amountMinor <= 0L) return null
        val cur = currencyOf(leg, a, base)
        val foreign = cur != up(base)
        val b = if (foreign) {
            if (leg.rateMicro <= 0L) return null
            Ledger.baseOf(leg.amountMinor, leg.rateMicro)
        } else {
            leg.amountMinor
        }
        if (b <= 0L) return null
        val sign = (if (leg.debit) 1L else -1L) * a.balanceSign
        return if (foreign) {
            Posting(
                a.id, b * sign, projectId, merchantId,
                origMinor = leg.amountMinor * sign,
                origCurrency = cur,
                rateMicro = leg.rateMicro
            )
        } else {
            Posting(a.id, b * sign, projectId, merchantId)
        }
    }

    /** 实时校验并给出借方 / 贷方合计。顺序：腿数 → 账户 → 金额 → 汇率 → 平衡。 */
    fun check(legs: List<SplitLeg>, accounts: Map<Long, Account>, base: String): SplitCheck {
        var debit = 0L
        var credit = 0L
        var problem: SplitProblem? = null

        fun fail(p: SplitProblem) {
            if (problem == null) problem = p
        }

        for (leg in legs) {
            val a = accounts[leg.accountId]
            if (a == null) {
                fail(if (leg.accountId == 0L) SplitProblem.NO_ACCOUNT else SplitProblem.BAD_ACCOUNT)
                continue
            }
            if (a.isGroup) {
                fail(SplitProblem.BAD_ACCOUNT)
                continue
            }
            if (leg.amountMinor <= 0L) {
                fail(SplitProblem.ZERO_AMOUNT)
                continue
            }
            val b = baseMinor(leg, a, base)
            if (b == null) {
                fail(SplitProblem.RATE_REQUIRED)
                continue
            }
            if (b <= 0L) {
                fail(SplitProblem.ZERO_AMOUNT)
                continue
            }
            if (leg.debit) debit += b else credit += b
        }
        val p = when {
            legs.size < 2 -> SplitProblem.TOO_FEW
            problem != null -> problem!!
            debit != credit -> SplitProblem.UNBALANCED
            else -> SplitProblem.OK
        }
        return SplitCheck(p, debit, credit)
    }

    /**
     * 由多腿草稿生成凭证。校验不通过返回 null；保留 id / updatedAt / 折扣等由调用方补。
     * 项目 / 商户维度挂到所有损益腿上（与单腿「维度挂在科目腿」一致）。
     */
    fun buildEntry(
        legs: List<SplitLeg>,
        accounts: Map<Long, Account>,
        base: String,
        date: String,
        memo: String = "",
        projectId: Long? = null,
        merchantId: Long? = null,
        timeMin: String = "",
        discountMinor: Long = 0L,
        discountNote: String = "",
        id: Long = 0L,
        updatedAt: Long = 0L
    ): Entry? {
        if (!check(legs, accounts, base).ok) return null
        val ps = ArrayList<Posting>(legs.size)
        for (leg in legs) {
            val a = accounts[leg.accountId] ?: return null
            val pnl = a.type == AccType.EXPENSE || a.type == AccType.INCOME
            ps.add(posting(leg, a, base, if (pnl) projectId else null, if (pnl) merchantId else null) ?: return null)
        }
        if (ps.isEmpty()) return null
        return Entry(
            id = id,
            date = date,
            memo = memo,
            discountMinor = discountMinor,
            discountNote = discountNote,
            timeMin = timeMin,
            baseCurrency = up(base),
            updatedAt = updatedAt,
            postings = ps
        )
    }

    /** 已有凭证 → 多腿草稿（编辑多腿 / 导入的 3+ 腿凭证时用）。保留原币与汇率快照。 */
    fun fromEntry(e: Entry, accounts: Map<Long, Account>, base: String): List<SplitLeg> {
        val baseU = up(base)
        return e.postings.map { p ->
            val a = accounts[p.accountId]
            val sign = a?.balanceSign ?: 1L
            val debit = p.amountMinor * sign >= 0L
            val origCur = up(p.origCurrency)
            val foreign = origCur.isNotEmpty() && origCur != baseU
            val mag = if (foreign) {
                val o = kotlin.math.abs(p.origMinor)
                if (o > 0L) o else kotlin.math.abs(p.amountMinor)
            } else {
                kotlin.math.abs(p.amountMinor)
            }
            SplitLeg(
                accountId = p.accountId,
                amountMinor = mag,
                debit = debit,
                currency = if (foreign) origCur else baseU,
                rateMicro = if (foreign) (if (p.rateMicro > 0L) p.rateMicro else MICRO) else MICRO
            )
        }
    }

    private fun samePostings(a: Entry, b: Entry): Boolean {
        fun norm(p: Posting): Posting = p.copy(projectId = null, merchantId = null)
        val cmp = compareBy<Posting>(
            { it.accountId }, { it.amountMinor }, { it.origMinor }, { it.origCurrency }, { it.rateMicro }
        )
        return a.postings.map(::norm).sortedWith(cmp) == b.postings.map(::norm).sortedWith(cmp)
    }

    /**
     * 判定一张凭证能否由现有单腿表单无损重建；能则返回回填参数。
     *
     * 关键不是「看像不像支出」，而是真的用单腿的工厂函数重建一遍 postings 再逐项比较；
     * 借贷方向、外币原币、金额舍入对不上就判为多腿，避免打开编辑后悄悄改坏账。
     */
    fun simpleDraft(e: Entry, accounts: Map<Long, Account>, base: String): SimpleDraft? {
        if (e.postings.size != 2) return null
        val baseU = up(base)
        val legs = e.postings
        val accs = legs.map { accounts[it.accountId] ?: return null }
        if (accs.any { it.isGroup }) return null
        val pnlIdx = legs.indices.filter { accs[it].isExpenseSide }
        val balIdx = legs.indices.filter { accs[it].isBalanceSide }

        if (pnlIdx.size == 1 && balIdx.size == 1) {
            val pi = pnlIdx[0]
            val bi = balIdx[0]
            val pa = accs[pi]
            val ba = accs[bi]
            val pl = legs[pi]
            val bl = legs[bi]
            val income = pa.type == AccType.INCOME
            if (pl.origCurrency.isNotEmpty() || pl.amountMinor <= 0L) return null
            val blCur = up(bl.origCurrency)
            val foreign = blCur.isNotEmpty() && blCur != baseU
            // 单腿保存时币种取账户币种；原币快照对不上账户币种就交给多腿编辑。
            if (up(ba.currency) != baseU && !foreign) return null
            if (foreign && blCur != up(ba.currency)) return null
            if (foreign && blCur != up(bl.origCurrency)) return null
            val blMag = if (foreign) kotlin.math.abs(bl.origMinor) else kotlin.math.abs(bl.amountMinor)
            if (blMag <= 0L) return null
            val rate = if (foreign) bl.rateMicro else MICRO
            if (foreign && rate <= 0L) return null
            val amount = blMag
            val candidate = if (income) {
                if (foreign) Ledger.incomeFx("", amount, blCur, rate, pa.id, ba.id, accountType = ba.ledgerType)
                else Ledger.income("", amount, pa.id, ba.id, accountType = ba.ledgerType)
            } else {
                if (foreign) Ledger.expenseFx("", amount, blCur, rate, pa.id, ba.id, accountType = ba.ledgerType)
                else Ledger.expense("", amount, pa.id, ba.id, accountType = ba.ledgerType)
            }
            if (candidate.postings.any { it.amountMinor == 0L }) return null
            if (!samePostings(e, candidate)) return null
            return SimpleDraft(
                income = income,
                transfer = false,
                categoryId = pa.id,
                accountId = ba.id,
                toAccountId = 0L,
                amountMinor = amount,
                rateMicro = if (foreign) rate else 0L
            )
        }

        if (pnlIdx.isEmpty() && balIdx.size == 2) {
            // 转账：借 = 转入（to），贷 = 转出（from），与 Ledger.transfer 的符号一致。
            val i0 = balIdx[0]
            val i1 = balIdx[1]
            fun debit(i: Int): Boolean = legs[i].amountMinor * accs[i].balanceSign > 0L
            val toI = when {
                debit(i0) && !debit(i1) -> i0
                debit(i1) && !debit(i0) -> i1
                else -> return null
            }
            val fromI = if (toI == i0) i1 else i0
            val fromA = accs[fromI]
            val toA = accs[toI]
            val from = legs[fromI]
            val to = legs[toI]

            fun tryTransfer(amount: Long, rate: Long, origIsFrom: Boolean): SimpleDraft? {
                val cand = if (rate > 0L && rate != MICRO) {
                    val cur = if (origIsFrom) up(from.origCurrency) else up(to.origCurrency)
                    if (cur.isEmpty()) return null
                    Ledger.transferFx("", amount, cur, rate, fromA, toA, origIsFrom = origIsFrom)
                } else {
                    Ledger.transfer("", amount, fromA, toA)
                }
                if (cand.postings.any { it.amountMinor == 0L }) return null
                if (!samePostings(e, cand)) return null
                return SimpleDraft(
                    income = false, transfer = true, categoryId = 0L,
                    accountId = fromA.id, toAccountId = toA.id,
                    amountMinor = amount, rateMicro = if (rate > 0L) rate else 0L
                )
            }

            val fromCur = up(from.origCurrency)
            val toCur = up(to.origCurrency)
            val fromForeign = fromCur.isNotEmpty() && fromCur != baseU
            val toForeign = toCur.isNotEmpty() && toCur != baseU
            if (fromForeign && toForeign) return null
            if (fromForeign) {
                if (fromCur != up(fromA.currency) || from.rateMicro <= 0L) return null
                return tryTransfer(kotlin.math.abs(from.origMinor), from.rateMicro, true)
            }
            if (toForeign) {
                if (toCur != up(toA.currency) || to.rateMicro <= 0L) return null
                return tryTransfer(kotlin.math.abs(from.amountMinor), to.rateMicro, false)
            }
            return tryTransfer(kotlin.math.abs(from.amountMinor), 0L, false)
        }
        return null
    }

    fun isSimple(e: Entry, accounts: Map<Long, Account>, base: String): Boolean =
        simpleDraft(e, accounts, base) != null
}
