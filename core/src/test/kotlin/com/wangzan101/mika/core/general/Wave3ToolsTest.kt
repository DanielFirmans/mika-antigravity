package com.wangzan101.mika.core.general

import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.tool.ActionPass
import com.wangzan101.mika.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave3ToolsTest {
    @Test fun financeToolLogsTxTransferAndAsset() = runTest {
        val port = object : FinancePort {
            override suspend fun logTx(req: FinanceTxRequest) = FinanceOpResult(true, "logged ${req.amount}")
            override suspend fun transfer(fromCard: String, toCard: String, amount: Double, adminFee: Double, note: String) =
                FinanceOpResult(true, "$fromCard->$toCard:$amount")
            override suspend fun summary() = "balance=1252806 IDR"
            override suspend fun listCards() = "UOB, Chase, Xpresi"
            override suspend fun addAssetLot(symbol: String, side: String, quantity: Double, pricePerUnit: Double, currencyCode: String) =
                FinanceOpResult(true, "$side $quantity $symbol")
            override suspend fun portfolio() = "BTC PnL +12%"
            override suspend fun addRecurring(title: String, type: String, amount: Double, cardNameOrId: String, frequency: String, category: String) =
                FinanceOpResult(true, "recurring $title $frequency")
        }
        val d = toolDispatcher(FakeScreen(), finance = port)
        assertTrue(d.offeredNow().any { it.name == "finance_manage" })

        val tx = d.execute(Part.ToolCall("f1", "finance_manage", """{"op":"log_tx","txType":"charge","amount":28000,"merchant":"Kopi","category":"Jajan"}"""), ActionPass()).content
        assertEquals("true", tx["ok"]?.jsonPrimitive?.content)

        val tr = d.execute(Part.ToolCall("f2", "finance_manage", """{"op":"transfer","card":"UOB","toCard":"Chase","amount":50000}"""), ActionPass()).content
        assertEquals("true", tr["ok"]?.jsonPrimitive?.content)

        val lot = d.execute(Part.ToolCall("f3", "finance_manage", """{"op":"add_asset_lot","symbol":"BTC","side":"buy","quantity":0.01,"pricePerUnit":1500000000}"""), ActionPass()).content
        assertEquals("true", lot["ok"]?.jsonPrimitive?.content)
    }

    @Test fun emailToolSearchesAndReadsInbox() = runTest {
        val port = object : EmailPort {
            override suspend fun listRecent(limit: Int) = EmailQueryResult(true, listOf(EmailHeaderItem("10", "Invoice", "billing@x.com", "Today")))
            override suspend fun search(query: String, limit: Int) = EmailQueryResult(true, listOf(EmailHeaderItem("11", "Ticket $query", "air@x.com", "Today")))
            override suspend fun readMessage(uid: String) = EmailDetailResult(true, uid, "Invoice", "billing@x.com", "Today", "Total Rp 150.000")
        }
        val d = toolDispatcher(FakeScreen(), email = port)
        assertTrue(d.offeredNow().any { it.name == "email_read" })

        val sr = d.execute(Part.ToolCall("e1", "email_read", """{"op":"search","query":"Flight"}"""), ActionPass()).content
        assertEquals(1, sr["emails"]?.jsonArray?.size)

        val rd = d.execute(Part.ToolCall("e2", "email_read", """{"op":"read","uid":"10"}"""), ActionPass()).content
        assertEquals("Total Rp 150.000", rd["body"]?.jsonPrimitive?.content)
    }

    @Test fun quickControlControlsTorchAndVolume() = runTest {
        val port = object : QuickControlPort {
            override suspend fun setTorch(enabled: Boolean) = QuickControlResult(true, "torch=$enabled")
            override suspend fun setDnd(enabled: Boolean) = QuickControlResult(true, "dnd=$enabled")
            override suspend fun setVolumePercent(stream: String, percent: Int) = QuickControlResult(true, "$stream=$percent%")
            override suspend fun setBrightnessPercent(percent: Int) = QuickControlResult(true, "brightness=$percent%")
            override suspend fun mediaAction(action: String) = QuickControlResult(true, "media=$action")
            override suspend fun status() = QuickControlResult(true, "ok")
        }
        val d = toolDispatcher(FakeScreen(), quickControl = port)
        assertTrue(d.offeredNow().any { it.name == "quick_control" })

        val t = d.execute(Part.ToolCall("q1", "quick_control", """{"op":"torch","enabled":true}"""), ActionPass()).content
        assertEquals("torch=true", t["detail"]?.jsonPrimitive?.content)

        val v = d.execute(Part.ToolCall("q2", "quick_control", """{"op":"volume","stream":"media","percent":70}"""), ActionPass()).content
        assertEquals("media=70%", v["detail"]?.jsonPrimitive?.content)
    }
}
