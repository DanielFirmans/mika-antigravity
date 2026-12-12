package com.wangzan101.mika.finance

import kotlinx.serialization.Serializable
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

@Serializable
data class CurrencySpec(
    val code: String,
    val name: String,
    val symbol: String,
    val decimals: Int,
    val fallbackRateToIdr: Double,
)

object CurrencyCatalog {
    val ALL: List<CurrencySpec> = listOf(
        CurrencySpec("IDR", "Indonesian Rupiah", "Rp", 0, 1.0),
        CurrencySpec("USD", "US Dollar", "$", 2, 15_950.0),
        CurrencySpec("SGD", "Singapore Dollar", "S$", 2, 11_900.0),
        CurrencySpec("MYR", "Malaysian Ringgit", "RM", 2, 3_600.0),
        CurrencySpec("EUR", "Euro", "€", 2, 16_900.0),
        CurrencySpec("GBP", "British Pound", "£", 2, 20_250.0),
        CurrencySpec("JPY", "Japanese Yen", "¥", 0, 105.0),
        CurrencySpec("CNY", "Chinese Yuan", "¥", 2, 2_200.0),
        CurrencySpec("AUD", "Australian Dollar", "A$", 2, 10_350.0),
        CurrencySpec("KRW", "South Korean Won", "₩", 0, 11.4),
        CurrencySpec("THB", "Thai Baht", "฿", 2, 465.0),
        CurrencySpec("HKD", "Hong Kong Dollar", "HK$", 2, 2_050.0),
        CurrencySpec("TWD", "New Taiwan Dollar", "NT$", 0, 495.0),
        CurrencySpec("PHP", "Philippine Peso", "₱", 2, 275.0),
        CurrencySpec("VND", "Vietnamese Dong", "₫", 0, 0.63),
        CurrencySpec("INR", "Indian Rupee", "₹", 2, 189.0),
        CurrencySpec("SAR", "Saudi Riyal", "SAR ", 2, 4_250.0),
        CurrencySpec("AED", "UAE Dirham", "AED ", 2, 4_340.0),
        CurrencySpec("CHF", "Swiss Franc", "CHF ", 2, 18_100.0),
        CurrencySpec("CAD", "Canadian Dollar", "C$", 2, 11_400.0),
        CurrencySpec("NZD", "New Zealand Dollar", "NZ$", 2, 9_450.0),
    )

    val byCode: Map<String, CurrencySpec> = ALL.associateBy { it.code }

    fun spec(code: String): CurrencySpec = byCode[code.uppercase(Locale.ROOT)] ?: ALL.first()

    fun rateToIdr(code: String, liveRates: Map<String, Double>): Double {
        val c = code.uppercase(Locale.ROOT)
        if (c == "IDR") return 1.0
        return liveRates[c]?.takeIf { it > 0.0 } ?: spec(c).fallbackRateToIdr
    }

    fun convert(amount: Double, fromCode: String, toCode: String, liveRates: Map<String, Double>): Double {
        val from = fromCode.uppercase(Locale.ROOT)
        val to = toCode.uppercase(Locale.ROOT)
        if (from == to) return amount
        val inIdr = amount * rateToIdr(from, liveRates)
        return inIdr / rateToIdr(to, liveRates)
    }

    fun format(amount: Double, code: String = "IDR", includeSymbol: Boolean = true, signed: Boolean = false): String {
        val s = spec(code)
        val absVal = abs(amount)
        val nf = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = if (s.decimals == 0) 0 else if (absVal >= 1000) 0 else s.decimals
            maximumFractionDigits = s.decimals
        }
        val numStr = if (s.decimals == 0) nf.format(absVal.roundToLong()) else nf.format(absVal)
        val prefix = when {
            signed && amount > 0.0 -> "+"
            amount < 0.0 -> "-"
            else -> ""
        }
        return if (includeSymbol) "$prefix${s.symbol} $numStr" else "$prefix$numStr"
    }

    /**
     * Clean Worthful-style currency formatter:
     * - Uses US grouping (`1,181,806`) and strips `.00` on exact integer amounts.
     * - Omits repeated currency symbol for [baseCurrency] unless [showBaseSymbol] is true,
     *   while keeping the symbol for foreign currencies (e.g. `US$ 120`, `S$ 45.50`).
     */
    fun formatClean(
        amount: Double,
        code: String = "IDR",
        baseCurrency: String = "IDR",
        signed: Boolean = false,
        showBaseSymbol: Boolean = false,
    ): String {
        val s = spec(code)
        val absVal = abs(amount)
        val isZero = absVal < 1e-6
        val showSymbol = showBaseSymbol || !s.code.equals(baseCurrency, ignoreCase = true)
        val prefix = when {
            isZero -> ""
            signed && amount > 0.0 -> "+"
            amount < 0.0 -> "-"
            else -> ""
        }
        val roundedInt = absVal.roundToLong()
        val isWhole = abs(absVal - roundedInt.toDouble()) < 1e-4
        val nf = NumberFormat.getNumberInstance(Locale.US).apply {
            if (s.decimals == 0 || isWhole) {
                minimumFractionDigits = 0
                maximumFractionDigits = 0
            } else {
                minimumFractionDigits = s.decimals
                maximumFractionDigits = s.decimals
            }
        }
        val numStr = if (s.decimals == 0 || isWhole) nf.format(roundedInt) else nf.format(absVal)
        return if (showSymbol) "$prefix${s.symbol} $numStr" else "$prefix$numStr"
    }

    fun formatCompactIdr(amount: Double): String {
        val a = abs(amount)
        val sign = if (amount < 0) "-" else ""
        return when {
            a >= 1_000_000_000.0 -> String.format(Locale.US, "%s%.2fB", sign, a / 1_000_000_000.0)
            a >= 1_000_000.0 -> String.format(Locale.US, "%s%.1fM", sign, a / 1_000_000.0)
            a >= 10_000.0 -> String.format(Locale.US, "%s%dK", sign, (a / 1_000.0).roundToLong())
            else -> format(amount, "IDR", includeSymbol = false)
        }
    }
}

@Serializable
enum class CardKind { Debit, Credit, EWallet, Cash, Savings }

@Serializable
enum class CardSkinPreset {
    // Classic / starter skins (kept for backwards serialization compatibility)
    UobBlue,
    ChaseDebit,
    DbsPlatinum,
    SapphireReserve,
    XpresiDebit,
    BilibiliBoc,
    GradientObsidian,
    GradientEmerald,
    GradientGold,
    CustomImage,

    // High-Tier Global Card Gallery — Indonesia
    BcaSolitaire,
    MandiriPrioritas,
    BriPrioritas,
    BniEmerald,
    CimbPrivate,
    JagoBlack,

    // Global & USA Flagships
    CenturionBlack,
    PlatinumMetal,
    JpMorganReserve,
    AppleTitanium,

    // Asia Flagships
    DbsInsignia,
    UobReserve,
    OcbcPremier,
    HsbcJade,
    JcbTheClass,
    IcbcPrivateGold,

    // Europe & UAE Flagships
    RevolutUltra,
    CouttsSilk,
    EmiratesInfinite,
}

@Serializable
data class FinanceCategoryDef(
    val name: String,
    val iconKey: String = "Tag",
    val colorHex: Long = 0xFF34C759L,
)

@Serializable
enum class TxType { Charge, Payment, Transfer }

@Serializable
enum class RepeatFrequency { None, Daily, Weekly, Monthly, Yearly }

@Serializable
enum class TxSource { Manual, AiChat, ReceiptOcr, BankNotif, CsvImport, AutoSalary }

@Serializable
enum class AssetKind { Crypto, Stock, Gold, Forex, Other }

@Serializable
enum class LotSide { Buy, Sell }

@Serializable
data class WalletCard(
    val id: String,
    val name: String,
    val kind: CardKind = CardKind.Debit,
    val currencyCode: String = "IDR",
    val additionalCurrencies: List<String> = emptyList(),
    val balance: Double = 0.0,
    val creditLimit: Double? = null,
    val monthlyBudget: Double? = null,
    val skinPreset: CardSkinPreset = CardSkinPreset.UobBlue,
    val customImagePath: String? = null,
    val billingDay: Int? = null,
    val interestRatePct: Double? = null,
    val annualFee: Double? = null,
    val notes: String = "",
)

@Serializable
data class FinanceTransaction(
    val id: String,
    val type: TxType = TxType.Charge,
    val amount: Double,
    val currencyCode: String = "IDR",
    val cardId: String,
    val toCardId: String? = null,
    val merchantOrNote: String = "",
    val category: String = "Jajan",
    val isOnline: Boolean = false,
    val repeat: RepeatFrequency = RepeatFrequency.None,
    val pending: Boolean = false,
    val tags: List<String> = emptyList(),
    val adminFee: Double = 0.0,
    val reimbursed: Boolean = false,
    val excludeFromReports: Boolean = false,
    val timestampMs: Long = 0L,
    val source: TxSource = TxSource.Manual,
)

@Serializable
data class RecurringRule(
    val id: String,
    val title: String,
    val type: TxType = TxType.Payment,
    val amount: Double,
    val currencyCode: String = "IDR",
    val cardId: String,
    val category: String = "Gaji",
    val frequency: RepeatFrequency = RepeatFrequency.Monthly,
    val nextDueAtMs: Long,
    val enabled: Boolean = true,
    val isSubscription: Boolean = false,
)

@Serializable
data class PortfolioLot(
    val id: String,
    val side: LotSide = LotSide.Buy,
    val quantity: Double,
    val pricePerUnit: Double,
    val currencyCode: String = "IDR",
    val fee: Double = 0.0,
    val timestampMs: Long = 0L,
    val note: String = "",
)

@Serializable
data class PortfolioAsset(
    val id: String,
    val symbol: String,
    val name: String,
    val kind: AssetKind = AssetKind.Crypto,
    val coingeckoId: String? = null,
    val lots: List<PortfolioLot> = emptyList(),
    val lastMarketPriceUsd: Double? = null,
    val lastMarketPriceIdr: Double? = null,
    val priceChange24hPct: Double? = null,
    val manualPriceIdr: Double? = null,
    val priceUpdatedAtMs: Long = 0L,
    val categoryGroup: String = "Portofolio",
    val notes: String = "",
) {
    fun netQuantity(): Double = lots.sumOf { if (it.side == LotSide.Buy) it.quantity else -it.quantity }.coerceAtLeast(0.0)

    fun totalCostBasisIdr(liveRates: Map<String, Double>): Double {
        var boughtQty = 0.0
        var boughtCost = 0.0
        var soldQty = 0.0
        for (lot in lots.sortedBy { it.timestampMs }) {
            val priceIdr = CurrencyCatalog.convert(lot.pricePerUnit, lot.currencyCode, "IDR", liveRates)
            val feeIdr = CurrencyCatalog.convert(lot.fee, lot.currencyCode, "IDR", liveRates)
            if (lot.side == LotSide.Buy) {
                boughtQty += lot.quantity
                boughtCost += (lot.quantity * priceIdr) + feeIdr
            } else {
                soldQty += lot.quantity
            }
        }
        val net = (boughtQty - soldQty).coerceAtLeast(0.0)
        if (boughtQty <= 0.0 || net <= 0.0) return 0.0
        return boughtCost * (net / boughtQty)
    }

    fun avgBuyPriceIdr(liveRates: Map<String, Double>): Double {
        val qty = netQuantity()
        return if (qty > 0.0) totalCostBasisIdr(liveRates) / qty else 0.0
    }

    fun effectiveUnitPriceIdr(liveRates: Map<String, Double>): Double =
        manualPriceIdr?.takeIf { it > 0.0 }
            ?: lastMarketPriceIdr?.takeIf { it > 0.0 }
            ?: lastMarketPriceUsd?.let { CurrencyCatalog.convert(it, "USD", "IDR", liveRates) }
            ?: avgBuyPriceIdr(liveRates)

    fun currentValueIdr(liveRates: Map<String, Double>): Double = netQuantity() * effectiveUnitPriceIdr(liveRates)

    fun unrealizedPnLIdr(liveRates: Map<String, Double>): Double =
        currentValueIdr(liveRates) - totalCostBasisIdr(liveRates)

    fun unrealizedPnLPct(liveRates: Map<String, Double>): Double {
        val cost = totalCostBasisIdr(liveRates)
        return if (cost > 0.0) (unrealizedPnLIdr(liveRates) / cost) * 100.0 else 0.0
    }
}

@Serializable
data class PendingReviewNotice(
    val id: String,
    val appName: String,
    val title: String,
    val body: String,
    val detectedAmount: Double,
    val currencyCode: String = "IDR",
    val detectedMerchant: String,
    val suggestedType: TxType = TxType.Charge,
    val timestampMs: Long = 0L,
)

@Serializable
enum class WishlistStatus { Cooling, Purchased, Skipped }

@Serializable
data class WishlistItem(
    val id: String,
    val title: String,
    val amount: Double,
    val currencyCode: String = "IDR",
    val category: String = "Belanja",
    val note: String = "",
    val coolingHours: Int = 48,
    val createdAtMs: Long = 0L,
    val unlockAtMs: Long = 0L,
    val status: WishlistStatus = WishlistStatus.Cooling,
    val resolvedAtMs: Long? = null,
    val boughtCardId: String? = null,
) {
    fun remainingCoolingMs(nowMs: Long = System.currentTimeMillis()): Long =
        (unlockAtMs - nowMs).coerceAtLeast(0L)

    fun isCoolingDone(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs >= unlockAtMs

    fun coolingProgress(nowMs: Long = System.currentTimeMillis()): Float {
        val total = (unlockAtMs - createdAtMs).coerceAtLeast(1L)
        val elapsed = (nowMs - createdAtMs).coerceIn(0L, total)
        return (elapsed.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
    }
}

@Serializable
data class FinancePersistedState(
    val baseCurrency: String = "IDR",
    val hideBalances: Boolean = false,
    val monthlyBudget: Double = 5_000_000.0,
    val bankNotifCaptureEnabled: Boolean = false,
    val fxRatesToIdr: Map<String, Double> = emptyMap(),
    val fxUpdatedAtMs: Long = 0L,
    val cards: List<WalletCard> = emptyList(),
    val transactions: List<FinanceTransaction> = emptyList(),
    val recurringRules: List<RecurringRule> = emptyList(),
    val assets: List<PortfolioAsset> = emptyList(),
    val categories: List<String> = DEFAULT_CATEGORIES,
    val categoryDefs: List<FinanceCategoryDef> = emptyList(),
    val assetCategories: List<String> = DEFAULT_ASSET_CATEGORIES,
    val budgetsByCategory: Map<String, Double> = emptyMap(),
    val pendingReviews: List<PendingReviewNotice> = emptyList(),
    val wishlist: List<WishlistItem> = emptyList(),
    val impulseThresholdIdr: Double = 300_000.0,
    val impulseSavedTotalIdr: Double = 0.0,
) {
    companion object {
        val DEFAULT_ASSET_CATEGORIES: List<String> = emptyList()
        val DEFAULT_CATEGORIES: List<String> = emptyList()
    }
}

data class CardMonthStats(
    val startOfMonth: Double,
    val moneyIn: Double,
    val usedThisMonth: Double,
    val endingBalance: Double,
    val transactions: List<FinanceTransaction>,
)
