package com.wangzan101.mika.finance

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale

/**
 * Fetches live 0-API-key FX rates (open.er-api.com) and live Crypto / Tokenized Gold prices
 * (CoinGecko public API + Binance public fallback).
 */
internal object MarketPriceFetcher {
    private val json = Json { ignoreUnknownKeys = true }

    val COINGECKO_IDS = mapOf(
        "BTC" to "bitcoin",
        "ETH" to "ethereum",
        "SOL" to "solana",
        "BNB" to "binancecoin",
        "XRP" to "ripple",
        "USDT" to "tether",
        "USDC" to "usd-coin",
        "DOGE" to "dogecoin",
        "TON" to "the-open-network",
        "ADA" to "cardano",
        "AVAX" to "avalanche-2",
        "SUI" to "sui",
        "PEPE" to "pepe",
        "XAUT" to "tether-gold",
        "PAXG" to "pax-gold",
        "EMAS" to "tether-gold",
        "GOLD" to "tether-gold",
    )

    suspend fun fetchFxRatesToIdr(client: OkHttpClient): Map<String, Double>? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://open.er-api.com/v6/latest/USD")
            .header("User-Agent", "MikaFinance/1.0")
            .build()
        val body = runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull() ?: return@withContext null

        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return@withContext null
        val ratesObj = root["rates"]?.jsonObject ?: return@withContext null
        val usdToIdr = ratesObj["IDR"]?.jsonPrimitive?.doubleOrNull ?: return@withContext null

        val result = HashMap<String, Double>()
        result["IDR"] = 1.0
        result["USD"] = usdToIdr
        for (spec in CurrencyCatalog.ALL) {
            if (spec.code == "IDR" || spec.code == "USD") continue
            val usdToCur = ratesObj[spec.code]?.jsonPrimitive?.doubleOrNull
            if (usdToCur != null && usdToCur > 0.0) {
                result[spec.code] = usdToIdr / usdToCur
            }
        }
        result
    }

    data class AssetMarketQuote(
        val priceUsd: Double?,
        val priceIdr: Double?,
        val change24hPct: Double?,
    )

    suspend fun fetchCryptoQuotes(
        client: OkHttpClient,
        assets: List<PortfolioAsset>,
        usdToIdr: Double,
    ): Map<String, AssetMarketQuote> = withContext(Dispatchers.IO) {
        val out = HashMap<String, AssetMarketQuote>()
        val idsNeeded = assets.mapNotNull { asset ->
            val sym = asset.symbol.uppercase(Locale.ROOT)
            val cgId = asset.coingeckoId?.takeIf { it.isNotBlank() } ?: COINGECKO_IDS[sym]
            cgId?.let { asset.id to it }
        }
        if (idsNeeded.isNotEmpty()) {
            val uniqueIds = idsNeeded.map { it.second }.distinct().joinToString(",")
            val encoded = URLEncoder.encode(uniqueIds, "UTF-8")
            val url = "https://api.coingecko.com/api/v3/simple/price?ids=$encoded&vs_currencies=idr,usd&include_24hr_change=true"
            val body = runCatching {
                client.newCall(Request.Builder().url(url).header("User-Agent", "MikaFinance/1.0").build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    resp.body?.string()
                }
            }.getOrNull()

            if (body != null) {
                val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                if (root != null) {
                    for ((assetId, cgId) in idsNeeded) {
                        val obj = root[cgId]?.jsonObject ?: continue
                        val idr = obj["idr"]?.jsonPrimitive?.doubleOrNull
                        val usd = obj["usd"]?.jsonPrimitive?.doubleOrNull
                        val chg = obj["usd_24h_change"]?.jsonPrimitive?.doubleOrNull
                        if (idr != null || usd != null) {
                            val asset = assets.firstOrNull { it.id == assetId }
                            val isGramGold = asset?.symbol?.uppercase(Locale.ROOT) in setOf("EMAS", "GOLD", "XAU")
                            val factor = if (isGramGold) (1.0 / 31.1034768) else 1.0
                            out[assetId] = AssetMarketQuote(
                                priceUsd = usd?.let { it * factor },
                                priceIdr = idr?.let { it * factor },
                                change24hPct = chg,
                            )
                        }
                    }
                }
            }
        }

        // Binance public fallback for any crypto asset CoinGecko missed (e.g. rate limit)
        for (asset in assets) {
            if (asset.id in out || asset.kind != AssetKind.Crypto) continue
            val sym = asset.symbol.uppercase(Locale.ROOT)
            if (sym in setOf("USDT", "USDC")) {
                out[asset.id] = AssetMarketQuote(1.0, usdToIdr, 0.0)
                continue
            }
            val url = "https://api.binance.com/api/v3/ticker/24hr?symbol=${sym}USDT"
            val body = runCatching {
                client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    resp.body?.string()
                }
            }.getOrNull() ?: continue
            val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: continue
            val lastUsd = obj["lastPrice"]?.jsonPrimitive?.doubleOrNull ?: continue
            val chg = obj["priceChangePercent"]?.jsonPrimitive?.doubleOrNull
            out[asset.id] = AssetMarketQuote(
                priceUsd = lastUsd,
                priceIdr = lastUsd * usdToIdr,
                change24hPct = chg,
            )
        }
        out
    }
}
