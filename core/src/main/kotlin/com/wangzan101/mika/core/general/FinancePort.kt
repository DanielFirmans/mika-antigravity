package com.wangzan101.mika.core.general

/** Host bridge for Mika's Smart Finance, Multi-Currency Wallet Cards, Asset PnL Tracker, and Backup Importer. */
interface FinancePort {
    suspend fun logTx(req: FinanceTxRequest): FinanceOpResult
    suspend fun transfer(fromCard: String, toCard: String, amount: Double, adminFee: Double = 0.0, note: String = ""): FinanceOpResult
    suspend fun summary(): String
    suspend fun listCards(): String
    suspend fun addAssetLot(symbol: String, side: String, quantity: Double, pricePerUnit: Double, currencyCode: String): FinanceOpResult
    suspend fun portfolio(): String
    suspend fun addRecurring(title: String, type: String, amount: Double, cardNameOrId: String, frequency: String, category: String): FinanceOpResult

    suspend fun upsertCard(
        name: String,
        kind: String = "Debit",
        currencyCode: String = "IDR",
        balance: Double = 0.0,
        creditLimit: Double? = null,
        billingDay: Int? = null,
        skin: String? = null,
        cardId: String? = null,
    ): FinanceOpResult = FinanceOpResult(false, "upsert_card unsupported")

    suspend fun deleteCard(cardNameOrId: String): FinanceOpResult = FinanceOpResult(false, "delete_card unsupported")

    suspend fun listTransactions(limit: Int = 20, cardNameOrId: String? = null): String = "No transactions"

    suspend fun editTx(
        txId: String,
        amount: Double? = null,
        merchant: String? = null,
        category: String? = null,
        pending: Boolean? = null,
    ): FinanceOpResult = FinanceOpResult(false, "edit_tx unsupported")

    suspend fun deleteTx(txId: String): FinanceOpResult = FinanceOpResult(false, "delete_tx unsupported")

    suspend fun addManualAsset(
        name: String,
        value: Double,
        currencyCode: String = "IDR",
        categoryGroup: String = "Portofolio",
        kind: String = "Other",
    ): FinanceOpResult = FinanceOpResult(false, "add_manual_asset unsupported")

    suspend fun updateAsset(
        assetIdOrSymbol: String,
        newValueOrPrice: Double? = null,
        name: String? = null,
        categoryGroup: String? = null,
        isUnitPrice: Boolean = false,
    ): FinanceOpResult = FinanceOpResult(false, "update_asset unsupported")

    suspend fun deleteAsset(assetIdOrSymbol: String): FinanceOpResult = FinanceOpResult(false, "delete_asset unsupported")

    suspend fun refreshPrices(): FinanceOpResult = FinanceOpResult(false, "refresh_prices unsupported")

    suspend fun setSettings(
        baseCurrency: String? = null,
        monthlyBudget: Double? = null,
        hideBalances: Boolean? = null,
    ): FinanceOpResult = FinanceOpResult(false, "set_settings unsupported")

    suspend fun manageWishlist(
        action: String = "list",
        title: String? = null,
        amount: Double? = null,
        currencyCode: String = "IDR",
        id: String? = null,
        cardNameOrId: String? = null,
    ): String = "Wishlist unavailable"

    suspend fun importBackup(
        filePath: String? = null,
        rawContent: String? = null,
        replaceExisting: Boolean = false,
        targetCardNameOrId: String? = null,
    ): FinanceOpResult = FinanceOpResult(false, "import_backup unsupported")
}

data class FinanceTxRequest(
    val type: String,
    val amount: Double,
    val currencyCode: String = "IDR",
    val cardNameOrId: String? = null,
    val merchantOrNote: String = "",
    val category: String = "General",
    val pending: Boolean = false,
)

data class FinanceOpResult(
    val ok: Boolean,
    val message: String,
)
