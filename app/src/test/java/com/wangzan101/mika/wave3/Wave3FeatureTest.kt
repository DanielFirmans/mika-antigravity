package com.wangzan101.mika.wave3

import com.wangzan101.mika.finance.AssetKind
import com.wangzan101.mika.finance.CardKind
import com.wangzan101.mika.finance.CardSkinPreset
import com.wangzan101.mika.finance.CurrencyCatalog
import com.wangzan101.mika.finance.FinanceCategoryDef
import com.wangzan101.mika.finance.FinanceStore
import com.wangzan101.mika.finance.LotSide
import com.wangzan101.mika.finance.PortfolioAsset
import com.wangzan101.mika.finance.PortfolioLot
import com.wangzan101.mika.finance.WalletCard
import com.wangzan101.mika.toolkit.ClipKind
import com.wangzan101.mika.toolkit.ClipboardEntry
import com.wangzan101.mika.toolkit.SnapActEngine
import com.wangzan101.mika.toolkit.SnapEntityKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Wave3FeatureTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test fun currencyCatalogHasIdrPlusTwentyMajorCurrenciesAndConvertsCorrectly() {
        assertTrue(CurrencyCatalog.ALL.size >= 21)
        assertEquals("IDR", CurrencyCatalog.ALL.first().code)
        val rates = mapOf("USD" to 16_000.0, "SGD" to 12_000.0)
        assertEquals(160_000.0, CurrencyCatalog.convert(10.0, "USD", "IDR", rates), 0.01)
        assertEquals(15.0, CurrencyCatalog.convert(180_000.0, "IDR", "SGD", rates), 0.01)
    }

    @Test fun financeStoreStartsEmptyAndPersistsUserCardsAndCategories() {
        val dir = tmp.newFolder("finance-settings")
        val store = FinanceStore(dir) { 1_000L }
        assertTrue(store.current().cards.isEmpty())
        assertTrue(store.current().categories.isEmpty())
        assertTrue(store.current().assetCategories.isEmpty())
        assertTrue(store.current().categoryDefs.isEmpty())

        store.upsertCard(
            WalletCard(
                id = "c1",
                name = "BCA Solitaire",
                kind = CardKind.Debit,
                currencyCode = "IDR",
                balance = 25_000_000.0,
                skinPreset = CardSkinPreset.BcaSolitaire,
            )
        )
        store.upsertCard(
            WalletCard(
                id = "c2",
                name = "Amex Centurion",
                kind = CardKind.Credit,
                currencyCode = "USD",
                balance = 0.0,
                creditLimit = 10_000.0,
                skinPreset = CardSkinPreset.CenturionBlack,
            )
        )
        store.upsertCategoryDef(FinanceCategoryDef(name = "Kopi", iconKey = "Coffee", colorHex = 0xFF0A84FFL))
        store.reorderCards(listOf("c2", "c1"))
        store.setMonthlyBudget(8_500_000.0)
        store.setBankNotifCapture(true)

        val reloaded = FinanceStore(dir) { 2_000L }
        assertEquals(listOf("c2", "c1"), reloaded.current().cards.map { it.id })
        assertEquals(listOf("Kopi"), reloaded.current().categories)
        assertEquals("Coffee", reloaded.current().categoryDefs.first().iconKey)
        assertEquals(8_500_000.0, reloaded.current().monthlyBudget, 0.01)
        assertTrue(reloaded.current().bankNotifCaptureEnabled)
        assertEquals("15,000", CurrencyCatalog.formatClean(15_000.0, "IDR", "IDR"))
        assertEquals("US$ 120", CurrencyCatalog.formatClean(120.0, "USD", "IDR"))
    }

    @Test fun portfolioAssetCalculatesDcaCostBasisAndUnrealizedPnL() {
        val rates = mapOf("USD" to 16_000.0)
        val btc = PortfolioAsset(
            id = "ast_btc",
            symbol = "BTC",
            name = "Bitcoin",
            kind = AssetKind.Crypto,
            lots = listOf(
                PortfolioLot(id = "l1", side = LotSide.Buy, quantity = 0.05, pricePerUnit = 900_000_000.0, currencyCode = "IDR", timestampMs = 1L),
                PortfolioLot(id = "l2", side = LotSide.Buy, quantity = 0.05, pricePerUnit = 1_100_000_000.0, currencyCode = "IDR", timestampMs = 2L),
            ),
            lastMarketPriceIdr = 1_200_000_000.0,
        )
        assertEquals(0.1, btc.netQuantity(), 1e-9)
        assertEquals(100_000_000.0, btc.totalCostBasisIdr(rates), 1.0)
        assertEquals(120_000_000.0, btc.currentValueIdr(rates), 1.0)
        assertEquals(20_000_000.0, btc.unrealizedPnLIdr(rates), 1.0)
        assertEquals(20.0, btc.unrealizedPnLPct(rates), 0.01)
    }

    @Test fun snapActEngineDetectsTrackingPricesUrlsContactsAndTimes() {
        val sample = "Resi Shopee SPXID1234567890, harga USD 25, link https://vt.tiktok.com/ZS999/, hub 0812-3456-7890 jam 14:30 email mika@example.com"
        val entities = SnapActEngine.parseEntities(sample, mapOf("USD" to 16_000.0))
        val kinds = entities.map { it.kind }.toSet()
        assertTrue(SnapEntityKind.TrackingNumber in kinds)
        assertTrue(SnapEntityKind.PriceCurrency in kinds)
        assertTrue(SnapEntityKind.UrlLink in kinds)
        assertTrue(SnapEntityKind.PhoneNumber in kinds)
        assertTrue(SnapEntityKind.DateTime in kinds)
        assertTrue(SnapEntityKind.EmailAddress in kinds)
    }

    @Test fun clipboardEntryClassifiesUrlsAndNumbers() {
        assertEquals(ClipKind.Url, ClipboardEntry("c1", "https://github.com/DanielFirmans/mika-antigravity").kind())
        assertEquals(ClipKind.NumberOrPrice, ClipboardEntry("c2", "250000").kind())
        assertEquals(ClipKind.Text, ClipboardEntry("c3", "Catatan rapat pagi ini di ruang utama").kind())
    }
}
