package com.wangzan101.mika.finance.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.finance.CardSkinPreset
import com.wangzan101.mika.finance.CurrencyCatalog
import com.wangzan101.mika.finance.WalletCard
import com.wangzan101.mika.ui.components.FinanceNumType
import com.wangzan101.mika.ui.theme.MikaType

internal fun drawableForPreset(preset: CardSkinPreset): Int? = when (preset) {
    CardSkinPreset.UobBlue -> R.drawable.card_skin_uob
    CardSkinPreset.ChaseDebit -> R.drawable.card_skin_chase_debit
    CardSkinPreset.DbsPlatinum -> R.drawable.card_skin_dbs
    CardSkinPreset.SapphireReserve -> R.drawable.card_skin_sapphire
    CardSkinPreset.XpresiDebit -> R.drawable.card_skin_xpresi
    CardSkinPreset.BilibiliBoc -> R.drawable.card_skin_bilibili_boc
    else -> null
}

internal fun brushForPreset(preset: CardSkinPreset): Brush {
    val spec = highTierCardSpec(preset)
    if (spec != null) return Brush.linearGradient(spec.bgColors)
    return when (preset) {
        CardSkinPreset.GradientObsidian -> Brush.linearGradient(listOf(Color(0xFF13151B), Color(0xFF242833)))
        CardSkinPreset.GradientEmerald -> Brush.linearGradient(listOf(Color(0xFF0A392B), Color(0xFF137353)))
        CardSkinPreset.GradientGold -> Brush.linearGradient(listOf(Color(0xFF3A2A12), Color(0xFF836125)))
        else -> Brush.linearGradient(listOf(Color(0xFF171C28), Color(0xFF2B354A)))
    }
}

@Composable
internal fun WalletCardGraphic(
    card: WalletCard,
    hideBalances: Boolean,
    modifier: Modifier = Modifier,
    showTopRightBalancePill: Boolean = false,
    baseCurrency: String = "IDR",
) {
    val shape = RoundedCornerShape(18.dp)
    val customBitmap = remember(card.customImagePath, card.skinPreset) {
        val path = card.customImagePath
        if (card.skinPreset == CardSkinPreset.CustomImage && !path.isNullOrBlank()) {
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        } else null
    }
    val drawableRes = remember(card.skinPreset) { drawableForPreset(card.skinPreset) }
    val highTierSpec = remember(card.skinPreset) { highTierCardSpec(card.skinPreset) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.586f)
            .clip(shape)
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape),
    ) {
        when {
            customBitmap != null -> {
                Image(
                    bitmap = customBitmap,
                    contentDescription = card.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.08f), Color.Black.copy(alpha = 0.56f))
                            )
                        )
                )
            }
            drawableRes != null -> {
                Image(
                    painter = painterResource(drawableRes),
                    contentDescription = card.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.05f), Color.Black.copy(alpha = 0.25f))
                            )
                        )
                )
            }
            highTierSpec != null -> {
                val sub = buildString {
                    append(card.kind.name)
                    if (card.billingDay != null && card.kind.name == "Credit") append(" · Due ${card.billingDay}")
                }
                HighTierCardArtCanvas(
                    spec = highTierSpec,
                    modifier = Modifier.fillMaxSize(),
                    compactThumb = false,
                    cardLabelOverride = card.name,
                    subLabel = sub,
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(brushForPreset(card.skinPreset)),
                )
            }
        }

        // Fallback label overlay on custom photos / raw gradients without canvas chrome
        if (customBitmap != null || (drawableRes == null && highTierSpec == null)) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 16.dp, vertical = 13.dp),
            ) {
                Text(
                    text = card.name,
                    color = Color.White,
                    style = MikaType.Title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${card.kind.name} · ${card.currencyCode}",
                    color = Color.White.copy(alpha = 0.72f),
                    style = MikaType.Caption,
                )
            }
        }

        // Frosted Worthful-style balance pill on every stacked card
        if (showTopRightBalancePill) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.70f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = if (hideBalances) "••••" else CurrencyCatalog.formatClean(
                        amount = card.balance,
                        code = card.currencyCode,
                        baseCurrency = baseCurrency,
                    ),
                    style = FinanceNumType.Badge,
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun WalletCardThumb(
    card: WalletCard,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    val customBitmap = remember(card.customImagePath, card.skinPreset) {
        val path = card.customImagePath
        if (card.skinPreset == CardSkinPreset.CustomImage && !path.isNullOrBlank()) {
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        } else null
    }
    val drawableRes = remember(card.skinPreset) { drawableForPreset(card.skinPreset) }
    val highTierSpec = remember(card.skinPreset) { highTierCardSpec(card.skinPreset) }

    Box(
        modifier = modifier
            .size(width = 44.dp, height = 28.dp)
            .clip(shape)
            .border(0.75.dp, Color.White.copy(alpha = 0.16f), shape),
    ) {
        when {
            customBitmap != null -> Image(
                bitmap = customBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            drawableRes != null -> Image(
                painter = painterResource(drawableRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            highTierSpec != null -> HighTierCardArtCanvas(
                spec = highTierSpec,
                modifier = Modifier.fillMaxSize(),
                compactThumb = true,
            )
            else -> Box(modifier = Modifier.fillMaxSize().background(brushForPreset(card.skinPreset)))
        }
    }
}
