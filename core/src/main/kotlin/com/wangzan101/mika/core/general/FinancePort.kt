package com.wangzan101.mika.core.general

/** Host bridge for Mika's Smart Finance, Multi-Currency Wallet Cards, and Asset PnL Tracker. */
interface FinancePort {
    suspend fun logTx(req: FinanceTxRequest): FinanceOpResult
    suspend fun transfer(fromCard: String, toCard: String, amount: Double, adminFee: Double = 0.0, note: String = ""): FinanceOpResult
    suspend fun summary(): String
    suspend fun listCards(): String
    suspend fun addAssetLot(symbol: String, side: String, quantity: Double, pricePerUnit: Double, currencyCode: String): FinanceOpResult
    suspend fun portfolio(): String
    suspend fun addRecurring(title: String, type: String, amount: Double, cardNameOrId: String, frequency: String, category: String): FinanceOpResult
}

data class FinanceTxRequest(
    val type: String,
    val amount: Double,
    val currencyCode: String = "IDR",
    val cardNameOrId: String? = null,
    val merchantOrNote: String = "",
    val category: String = "Jajan",
    val pending: Boolean = false,
)

data class FinanceOpResult(
    val ok: Boolean,
    val message: String,
)
