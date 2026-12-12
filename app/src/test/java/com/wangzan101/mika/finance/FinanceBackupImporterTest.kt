package com.wangzan101.mika.finance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FinanceBackupImporterTest {

    @Test
    fun importsWorthfulV2WithCreditLinesSpendingDedupeAndAssets() {
        val worthfulJson = """
            {
              "app": "worthful",
              "version": 2,
              "data": {
                "mainCurrency": "IDR",
                "currencyRates": {
                  "USD": 16000.0
                },
                "customCategories": {
                  "asset": ["Crypto", "Saham"]
                },
                "creditLines": [
                  {
                    "id": "card_uob",
                    "bankName": "UOB",
                    "productName": "Preferred Cash",
                    "type": "debit",
                    "currency": "IDR",
                    "openingBalance": 1000000.0,
                    "transactions": [
                      {
                        "id": "tx_salary",
                        "type": "income",
                        "amount": 500000.0,
                        "category": "Gaji",
                        "description": "Payroll",
                        "date": "2026-12-01"
                      }
                    ]
                  }
                ],
                "spendingEntries": [
                  {
                    "id": "sp_dup",
                    "depositTransactionId": "tx_salary",
                    "depositCreditLineId": "card_uob",
                    "type": "income",
                    "amount": 500000.0,
                    "category": "Gaji",
                    "description": "Duplicate Payroll"
                  },
                  {
                    "id": "sp_coffee",
                    "depositCreditLineId": "card_uob",
                    "type": "expense",
                    "amount": 45000.0,
                    "category": "Kopi",
                    "description": "Es Kopi Susu",
                    "date": "2026-12-02"
                  }
                ],
                "assets": [
                  {
                    "id": "ast_btc",
                    "name": "Bitcoin",
                    "category": "Crypto",
                    "lastPrice": 1500000000.0,
                    "lastPriceCurrency": "IDR",
                    "instrument": {
                      "kind": "crypto",
                      "symbol": "BTC",
                      "currency": "IDR"
                    },
                    "lots": [
                      {
                        "id": "lot_1",
                        "type": "buy",
                        "units": 0.01,
                        "price": 1200000000.0,
                        "currency": "IDR",
                        "date": "2026-11-15"
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val empty = FinancePersistedState()
        val out = FinanceBackupImporter.parseAndMerge(worthfulJson, empty, nowMs = 1_797_000_000_000L)

        assertTrue(out.result.format.contains("Worthful", ignoreCase = true))
        assertEquals(1, out.result.cardsAdded)
        assertEquals(2, out.result.transactionsAdded) // sp_dup deduplicated against tx_salary
        assertEquals(1, out.result.assetsAdded)

        val st = out.nextState
        assertEquals(16000.0, st.fxRatesToIdr["USD"] ?: 0.0, 0.01)
        val uob = st.cards.first { it.id == "card_uob" }
        assertEquals(CardKind.Debit, uob.kind)
        // 1,000,000 opening + 500,000 salary - 45,000 coffee = 1,455,000
        assertEquals(1_455_000.0, uob.balance, 0.01)

        val btc = st.assets.first { it.id == "ast_btc" }
        assertEquals(AssetKind.Crypto, btc.kind)
        assertEquals("BTC", btc.symbol)
        assertEquals(1, btc.lots.size)
        assertEquals(0.01, btc.lots.first().quantity, 1e-8)
        assertTrue(st.assetCategories.containsAll(listOf("Crypto", "Saham")))
        assertTrue(st.categories.containsAll(listOf("Gaji", "Kopi")))
    }

    @Test
    fun roundTripsMikaJsonWithMergeAndReplaceModes() {
        val original = FinancePersistedState(
            baseCurrency = "IDR",
            cards = listOf(
                WalletCard(id = "c1", name = "BCA Solitaire", kind = CardKind.Debit, balance = 5_000_000.0),
            ),
            categories = listOf("Makan"),
            transactions = listOf(
                FinanceTransaction(id = "t1", type = TxType.Charge, amount = 50_000.0, cardId = "c1", merchantOrNote = "Lunch", category = "Makan"),
            ),
        )
        val json = FinanceBackupImporter.exportMikaJson(original)

        val extra = FinancePersistedState(
            baseCurrency = "IDR",
            cards = listOf(WalletCard(id = "c2", name = "Wise USD", kind = CardKind.EWallet, currencyCode = "USD", balance = 100.0)),
            categories = listOf("Travel"),
        )
        val merged = FinanceBackupImporter.parseAndMerge(json, extra, replaceExisting = false)
        assertEquals(2, merged.nextState.cards.size)
        assertEquals(1, merged.result.cardsAdded)
        assertEquals(1, merged.result.transactionsAdded)

        val replaced = FinanceBackupImporter.parseAndMerge(json, extra, replaceExisting = true)
        assertEquals(1, replaced.nextState.cards.size)
        assertEquals("c1", replaced.nextState.cards.single().id)
    }

    @Test
    fun importsDatedCsvIntoSelectedCard() {
        val csv = """
            date,type,amount,currency,category,merchant
            2026-12-10,expense,75000,IDR,Transport,GrabCar
            2026-12-11,income,200000,IDR,Refund,Cashback
        """.trimIndent()
        val initial = FinancePersistedState(
            cards = listOf(WalletCard(id = "card_main", name = "Main", kind = CardKind.Debit, balance = 500_000.0)),
        )
        val out = FinanceBackupImporter.parseAndMerge(csv, initial, targetCardIdForCsv = "card_main")
        assertEquals("CSV Statement", out.result.format)
        assertEquals(2, out.result.transactionsAdded)
        val main = out.nextState.cards.single()
        // 500,000 - 75,000 + 200,000 = 625,000
        assertEquals(625_000.0, main.balance, 0.01)
    }
}
