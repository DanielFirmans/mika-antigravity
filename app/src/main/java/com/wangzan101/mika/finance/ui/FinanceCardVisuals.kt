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
import com.wangzan101.mika.R
import com.wangzan101.mika.finance.CardSkinPreset
import com.wangzan101.mika.finance.CurrencyCatalog
import com.wangzan101.mika.finance.WalletCard
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaType
import java.io.File

internal fun drawableForPreset(preset: CardSkinPreset): Int? = when (preset) {
    CardSkinPreset.UobBlue -> R.drawable.card_skin_uob
    CardSkinPreset.ChaseDebit -> R.drawable.card_skin_chase_debit
    CardSkinPreset.DbsPlatinum -> R.drawable.card_skin_dbs
    CardSkinPreset.SapphireReserve -> R.drawable.card_skin_sapphire
    CardSkinPreset.XpresiDebit -> R.drawable.card_skin_xpresi
    CardSkinPreset.BilibiliBoc -> R.drawable.card_skin_bilibili_boc
    else -> null
}

internal fun brushForPreset(preset: CardSkinPreset): Brush = when (preset) {
    CardSkinPreset.GradientEmerald -> Brush.linearGradient(listOf(Color(0xFF0B3D2E), Color(0xFF147A58)))
    CardSkinPreset.GradientGold -> Brush.linearGradient(listOf(Color(0xFF423015), Color(0xFF8C6928)))
    else -> Brush.linearGradient(listOf(Color(0xFF161A22), Color(0xFF283042)))
}

@Composable
internal fun WalletCardGraphic(
    card: WalletCard,
    hideBalances: Boolean,
    modifier: Modifier = Modifier,
    showTopRightBalancePill: Boolean = false,
) {
    val customBitmap = remember(card.customImagePath, card.skinPreset) {
        if (card.skinPreset == CardSkinPreset.CustomImage && !card.customImagePath.isNullOrBlank()) {
            val f = File(card.customImagePath)
            if (f.isFile) runCatching { BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }.getOrNull()
            else null
        } else null
    }
    val drawableRes = drawableForPreset(card.skinPreset)
    val shape = RoundedCornerShape(18.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.586f)
            .clip(shape)
            .border(0.75.dp, Color.White.copy(alpha = 0.14f), shape),
    ) {
        when {
            customBitmap != null -> {
                Image(
                    bitmap = customBitmap,
                    contentDescription = card.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            drawableRes != null -> {
                Image(
                    painter = painterResource(drawableRes),
                    contentDescription = card.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(brushForPreset(card.skinPreset))
                        .padding(18.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = card.name,
                                style = MikaType.Title,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = card.currencyCode,
                                style = MikaType.Label,
                                color = Color.White.copy(alpha = 0.78f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Text(
                                text = card.kind.name,
                                style = MikaType.Caption,
                                color = Color.White.copy(alpha = 0.72f),
                            )
                            Text(
                                text = if (hideBalances) "••••" else CurrencyCatalog.format(card.balance, card.currencyCode),
                                style = MikaType.BodyStrong,
                                color = Color.White,
                            )
                        }
                    }
                }
            }
        }

        if (showTopRightBalancePill) {
            Text(
                text = if (hideBalances) "••••" else CurrencyCatalog.format(card.balance, card.currencyCode, includeSymbol = false),
                style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 10.dp, end = 12.dp)
                    .clip(MikaShapes.Pill)
                    .background(Color.Black.copy(alpha = 0.56f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
internal fun WalletCardThumb(
    card: WalletCard,
    modifier: Modifier = Modifier,
) {
    val customBitmap = remember(card.customImagePath, card.skinPreset) {
        if (card.skinPreset == CardSkinPreset.CustomImage && !card.customImagePath.isNullOrBlank()) {
            val f = File(card.customImagePath)
            if (f.isFile) runCatching { BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() }.getOrNull()
            else null
        } else null
    }
    val drawableRes = drawableForPreset(card.skinPreset)
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .size(width = 34.dp, height = 22.dp)
            .clip(shape),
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
            else -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(brushForPreset(card.skinPreset)),
            )
        }
    }
}
