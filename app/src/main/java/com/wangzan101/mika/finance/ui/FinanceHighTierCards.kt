package com.wangzan101.mika.finance.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.finance.CardKind
import com.wangzan101.mika.finance.CardSkinPreset
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class CardRegion(val label: String) {
    All("All"),
    Indonesia("Indonesia"),
    GlobalUsa("Global & USA"),
    Asia("Asia"),
    EuropeUae("Europe & UAE"),
    Classic("Classic"),
}

internal enum class CardPatternKind {
    MetalBrushed,
    GuillocheWave,
    GeometricFacet,
    MinimalTitanium,
    AuroraSilk,
    EmirateGold,
    EmeraldJade,
    CarbonMatrix,
}

internal data class CardDesignSpec(
    val preset: CardSkinPreset,
    val title: String,
    val issuer: String,
    val tierTag: String,
    val region: CardRegion,
    val defaultKind: CardKind,
    val defaultCurrency: String,
    val bgColors: List<Color>,
    val accentColor: Color,
    val textColor: Color = Color.White,
    val chipGold: Boolean = true,
    val patternKind: CardPatternKind = CardPatternKind.MetalBrushed,
    val network: String = "VISA INFINITE",
    val monogram: String = "",
)

internal val HIGH_TIER_CARD_CATALOG: List<CardDesignSpec> = listOf(
    // ── Indonesia Private & Priority ──
    CardDesignSpec(
        preset = CardSkinPreset.BcaSolitaire,
        title = "BCA Solitaire",
        issuer = "BCA Private",
        tierTag = "Invite Only",
        region = CardRegion.Indonesia,
        defaultKind = CardKind.Debit,
        defaultCurrency = "IDR",
        bgColors = listOf(Color(0xFF0A0D12), Color(0xFF1A2232), Color(0xFF0C1018)),
        accentColor = Color(0xFFD8DCE6),
        chipGold = false,
        patternKind = CardPatternKind.GuillocheWave,
        network = "MASTERCARD WORLD",
        monogram = "SOLITAIRE",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.MandiriPrioritas,
        title = "Mandiri Prioritas",
        issuer = "Bank Mandiri",
        tierTag = "World Elite",
        region = CardRegion.Indonesia,
        defaultKind = CardKind.Debit,
        defaultCurrency = "IDR",
        bgColors = listOf(Color(0xFF0B1730), Color(0xFF183668), Color(0xFF0A1426)),
        accentColor = Color(0xFFE5BA66),
        chipGold = true,
        patternKind = CardPatternKind.AuroraSilk,
        network = "VISA INFINITE",
        monogram = "PRIORITAS",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.BriPrioritas,
        title = "BRI Private",
        issuer = "Bank BRI",
        tierTag = "Private Wealth",
        region = CardRegion.Indonesia,
        defaultKind = CardKind.Debit,
        defaultCurrency = "IDR",
        bgColors = listOf(Color(0xFF0E1D38), Color(0xFF123266), Color(0xFF0A1428)),
        accentColor = Color(0xFFF3C66E),
        chipGold = true,
        patternKind = CardPatternKind.GuillocheWave,
        network = "MASTERCARD WORLD",
        monogram = "PRIVATE",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.BniEmerald,
        title = "BNI Emerald",
        issuer = "Bank BNI",
        tierTag = "Priority",
        region = CardRegion.Indonesia,
        defaultKind = CardKind.Debit,
        defaultCurrency = "IDR",
        bgColors = listOf(Color(0xFF062522), Color(0xFF0E4D45), Color(0xFF041A18)),
        accentColor = Color(0xFF64E2C8),
        chipGold = true,
        patternKind = CardPatternKind.EmeraldJade,
        network = "MASTERCARD WORLD",
        monogram = "EMERALD",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.CimbPrivate,
        title = "CIMB Niaga Private",
        issuer = "CIMB Preferred",
        tierTag = "Wealth Metal",
        region = CardRegion.Indonesia,
        defaultKind = CardKind.Credit,
        defaultCurrency = "IDR",
        bgColors = listOf(Color(0xFF28080D), Color(0xFF5A111D), Color(0xFF190509)),
        accentColor = Color(0xFFF2C879),
        chipGold = true,
        patternKind = CardPatternKind.GeometricFacet,
        network = "VISA INFINITE",
        monogram = "PREFERRED",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.JagoBlack,
        title = "Jago Prime Black",
        issuer = "Bank Jago",
        tierTag = "Digital Metal",
        region = CardRegion.Indonesia,
        defaultKind = CardKind.Debit,
        defaultCurrency = "IDR",
        bgColors = listOf(Color(0xFF121316), Color(0xFF20222A), Color(0xFF101114)),
        accentColor = Color(0xFFFFC847),
        chipGold = true,
        patternKind = CardPatternKind.GeometricFacet,
        network = "VISA SIGNATURE",
        monogram = "JAGO PRIME",
    ),

    // ── Global & USA Flagships ──
    CardDesignSpec(
        preset = CardSkinPreset.CenturionBlack,
        title = "Centurion Black",
        issuer = "AMERICAN EXPRESS",
        tierTag = "Titanium Metal",
        region = CardRegion.GlobalUsa,
        defaultKind = CardKind.Credit,
        defaultCurrency = "USD",
        bgColors = listOf(Color(0xFF0A0A0C), Color(0xFF1E2024), Color(0xFF08080A)),
        accentColor = Color(0xFFC8CCD4),
        chipGold = false,
        patternKind = CardPatternKind.MetalBrushed,
        network = "CENTURION",
        monogram = "CENTURION",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.PlatinumMetal,
        title = "Amex Platinum Metal",
        issuer = "AMERICAN EXPRESS",
        tierTag = "Brushed Steel",
        region = CardRegion.GlobalUsa,
        defaultKind = CardKind.Credit,
        defaultCurrency = "USD",
        bgColors = listOf(Color(0xFFB5BBC4), Color(0xFFE5E9F0), Color(0xFF9EA5B0)),
        accentColor = Color(0xFF2B313B),
        textColor = Color(0xFF14181F),
        chipGold = false,
        patternKind = CardPatternKind.MinimalTitanium,
        network = "AMEX PLATINUM",
        monogram = "PLATINUM",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.JpMorganReserve,
        title = "J.P. Morgan Reserve",
        issuer = "J.P. MORGAN",
        tierTag = "Palladium Metal",
        region = CardRegion.GlobalUsa,
        defaultKind = CardKind.Credit,
        defaultCurrency = "USD",
        bgColors = listOf(Color(0xFF161920), Color(0xFF2E3440), Color(0xFF12151B)),
        accentColor = Color(0xFFD6DAE4),
        chipGold = false,
        patternKind = CardPatternKind.CarbonMatrix,
        network = "VISA INFINITE",
        monogram = "RESERVE",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.AppleTitanium,
        title = "Titanium Clean Card",
        issuer = "TITANIUM",
        tierTag = "Laser Etched",
        region = CardRegion.GlobalUsa,
        defaultKind = CardKind.Credit,
        defaultCurrency = "USD",
        bgColors = listOf(Color(0xFFDDE1E8), Color(0xFFF3F5F8), Color(0xFFC5CBD6)),
        accentColor = Color(0xFF555D6A),
        textColor = Color(0xFF1D222A),
        chipGold = false,
        patternKind = CardPatternKind.MinimalTitanium,
        network = "MASTERCARD WORLD",
        monogram = "TITANIUM",
    ),

    // ── Asia Flagships ──
    CardDesignSpec(
        preset = CardSkinPreset.DbsInsignia,
        title = "DBS Insignia",
        issuer = "DBS PRIVATE",
        tierTag = "Invite Only",
        region = CardRegion.Asia,
        defaultKind = CardKind.Credit,
        defaultCurrency = "SGD",
        bgColors = listOf(Color(0xFF100C10), Color(0xFF281820), Color(0xFF0E0B0E)),
        accentColor = Color(0xFFE9BA6E),
        chipGold = true,
        patternKind = CardPatternKind.AuroraSilk,
        network = "VISA INFINITE",
        monogram = "INSIGNIA",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.UobReserve,
        title = "UOB Reserve",
        issuer = "UOB PRIVATE",
        tierTag = "Diamond Elite",
        region = CardRegion.Asia,
        defaultKind = CardKind.Credit,
        defaultCurrency = "SGD",
        bgColors = listOf(Color(0xFF0D1426), Color(0xFF1C2D4E), Color(0xFF0A101D)),
        accentColor = Color(0xFF8AB4FF),
        chipGold = false,
        patternKind = CardPatternKind.GeometricFacet,
        network = "VISA INFINITE",
        monogram = "RESERVE",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.OcbcPremier,
        title = "OCBC VOYAGE",
        issuer = "OCBC PREMIER",
        tierTag = "Duralumin Metal",
        region = CardRegion.Asia,
        defaultKind = CardKind.Credit,
        defaultCurrency = "SGD",
        bgColors = listOf(Color(0xFF12161E), Color(0xFF2B2226), Color(0xFF10131A)),
        accentColor = Color(0xFFFF6E6E),
        chipGold = false,
        patternKind = CardPatternKind.GuillocheWave,
        network = "VISA INFINITE",
        monogram = "VOYAGE",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.HsbcJade,
        title = "HSBC Jade Private",
        issuer = "HSBC JADE",
        tierTag = "Premier Wealth",
        region = CardRegion.Asia,
        defaultKind = CardKind.Credit,
        defaultCurrency = "HKD",
        bgColors = listOf(Color(0xFF071F1A), Color(0xFF13483D), Color(0xFF051814)),
        accentColor = Color(0xFFD6B976),
        chipGold = true,
        patternKind = CardPatternKind.EmeraldJade,
        network = "MASTERCARD WORLD",
        monogram = "JADE",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.JcbTheClass,
        title = "JCB The Class",
        issuer = "JCB PREMIER",
        tierTag = "Japan Black",
        region = CardRegion.Asia,
        defaultKind = CardKind.Credit,
        defaultCurrency = "JPY",
        bgColors = listOf(Color(0xFF08090C), Color(0xFF1B1F2A), Color(0xFF0A0B10)),
        accentColor = Color(0xFFE7C278),
        chipGold = true,
        patternKind = CardPatternKind.CarbonMatrix,
        network = "JCB THE CLASS",
        monogram = "THE CLASS",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.IcbcPrivateGold,
        title = "ICBC Centurion Gold",
        issuer = "ICBC PRIVATE",
        tierTag = "Bullion Gold",
        region = CardRegion.Asia,
        defaultKind = CardKind.Credit,
        defaultCurrency = "CNY",
        bgColors = listOf(Color(0xFF2B1E08), Color(0xFF6B4D18), Color(0xFF1E1505)),
        accentColor = Color(0xFFFFDF8E),
        chipGold = true,
        patternKind = CardPatternKind.EmirateGold,
        network = "UNIONPAY DIAMOND",
        monogram = "PRIVATE",
    ),

    // ── Europe & UAE Flagships ──
    CardDesignSpec(
        preset = CardSkinPreset.RevolutUltra,
        title = "Revolut Ultra",
        issuer = "REVOLUT",
        tierTag = "Platinum Plated",
        region = CardRegion.EuropeUae,
        defaultKind = CardKind.Debit,
        defaultCurrency = "EUR",
        bgColors = listOf(Color(0xFFC0C5CE), Color(0xFFE4E7ED), Color(0xFF9EA4AE)),
        accentColor = Color(0xFF20242C),
        textColor = Color(0xFF13161C),
        chipGold = false,
        patternKind = CardPatternKind.MinimalTitanium,
        network = "MASTERCARD WORLD",
        monogram = "ULTRA",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.CouttsSilk,
        title = "Coutts Silk Card",
        issuer = "COUTTS & CO",
        tierTag = "Royal Private",
        region = CardRegion.EuropeUae,
        defaultKind = CardKind.Credit,
        defaultCurrency = "GBP",
        bgColors = listOf(Color(0xFF131120), Color(0xFF2C234A), Color(0xFF0E0C18)),
        accentColor = Color(0xFFE4BA78),
        chipGold = true,
        patternKind = CardPatternKind.GuillocheWave,
        network = "VISA INFINITE",
        monogram = "SILK",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.EmiratesInfinite,
        title = "Dubai First Royale",
        issuer = "EMIRATES NBD",
        tierTag = "Royale Gold",
        region = CardRegion.EuropeUae,
        defaultKind = CardKind.Credit,
        defaultCurrency = "AED",
        bgColors = listOf(Color(0xFF0E0E10), Color(0xFF221F1A), Color(0xFF09090B)),
        accentColor = Color(0xFFF6D277),
        chipGold = true,
        patternKind = CardPatternKind.EmirateGold,
        network = "VISA INFINITE",
        monogram = "ROYALE",
    ),

    // ── Classic & Gradients ──
    CardDesignSpec(
        preset = CardSkinPreset.UobBlue,
        title = "UOB Preferred Cash",
        issuer = "UOB",
        tierTag = "Classic Silk",
        region = CardRegion.Classic,
        defaultKind = CardKind.Debit,
        defaultCurrency = "IDR",
        bgColors = listOf(Color(0xFF062C6E), Color(0xFF0D5BD6)),
        accentColor = Color(0xFF8EC5FF),
        chipGold = false,
        network = "MASTERCARD",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.ChaseDebit,
        title = "Chase Pay Debit",
        issuer = "CHASE",
        tierTag = "Classic Debit",
        region = CardRegion.Classic,
        defaultKind = CardKind.Debit,
        defaultCurrency = "USD",
        bgColors = listOf(Color(0xFF0C4AB2), Color(0xFF1976D2)),
        accentColor = Color(0xFFAAD4FF),
        chipGold = false,
        network = "VISA DEBIT",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.DbsPlatinum,
        title = "DBS Multi-Currency",
        issuer = "DBS",
        tierTag = "Multi-FX",
        region = CardRegion.Classic,
        defaultKind = CardKind.Debit,
        defaultCurrency = "SGD",
        bgColors = listOf(Color(0xFF141619), Color(0xFF2B2F36)),
        accentColor = Color(0xFFDADDE4),
        chipGold = false,
        network = "VISA PLATINUM",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.SapphireReserve,
        title = "Sapphire Reserve",
        issuer = "SAPPHIRE",
        tierTag = "Classic Metal",
        region = CardRegion.Classic,
        defaultKind = CardKind.Credit,
        defaultCurrency = "IDR",
        bgColors = listOf(Color(0xFF0B1C3D), Color(0xFF1C3D7A)),
        accentColor = Color(0xFFA6C8FF),
        chipGold = false,
        network = "VISA INFINITE",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.XpresiDebit,
        title = "Xpresi Debit",
        issuer = "XPRESI",
        tierTag = "Classic Youth",
        region = CardRegion.Classic,
        defaultKind = CardKind.Debit,
        defaultCurrency = "IDR",
        bgColors = listOf(Color(0xFF102854), Color(0xFF1F4E9E)),
        accentColor = Color(0xFF9AC2FF),
        chipGold = false,
        network = "GPN / MASTERCARD",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.BilibiliBoc,
        title = "BOC Bilibili UnionPay",
        issuer = "BANK OF CHINA",
        tierTag = "Collector",
        region = CardRegion.Classic,
        defaultKind = CardKind.Debit,
        defaultCurrency = "CNY",
        bgColors = listOf(Color(0xFF0F3D36), Color(0xFF287D6C)),
        accentColor = Color(0xFFFFD87D),
        chipGold = true,
        network = "UNIONPAY",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.GradientObsidian,
        title = "Obsidian Matte",
        issuer = "MIKA",
        tierTag = "Minimal",
        region = CardRegion.Classic,
        defaultKind = CardKind.Cash,
        defaultCurrency = "IDR",
        bgColors = listOf(Color(0xFF13151B), Color(0xFF242833)),
        accentColor = Color(0xFFB7C0D1),
        chipGold = false,
        patternKind = CardPatternKind.MetalBrushed,
        network = "WALLET",
        monogram = "OBSIDIAN",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.GradientEmerald,
        title = "Emerald Vault",
        issuer = "MIKA",
        tierTag = "Savings",
        region = CardRegion.Classic,
        defaultKind = CardKind.Savings,
        defaultCurrency = "IDR",
        bgColors = listOf(Color(0xFF0A392B), Color(0xFF137353)),
        accentColor = Color(0xFF7AF0BE),
        chipGold = true,
        patternKind = CardPatternKind.EmeraldJade,
        network = "SAVINGS",
        monogram = "EMERALD",
    ),
    CardDesignSpec(
        preset = CardSkinPreset.GradientGold,
        title = "Aurum Bullion",
        issuer = "MIKA",
        tierTag = "Reserve",
        region = CardRegion.Classic,
        defaultKind = CardKind.Credit,
        defaultCurrency = "IDR",
        bgColors = listOf(Color(0xFF3A2A12), Color(0xFF836125)),
        accentColor = Color(0xFFFFDF8D),
        chipGold = true,
        patternKind = CardPatternKind.EmirateGold,
        network = "RESERVE",
        monogram = "AURUM",
    ),
)

internal fun highTierCardSpec(preset: CardSkinPreset): CardDesignSpec? =
    HIGH_TIER_CARD_CATALOG.firstOrNull { it.preset == preset }

/** Ultra-crisp native Compose Canvas renderer for global high-tier metal & private wealth cards. */
@Composable
internal fun HighTierCardArtCanvas(
    spec: CardDesignSpec,
    modifier: Modifier = Modifier,
    compactThumb: Boolean = false,
    cardLabelOverride: String? = null,
    subLabel: String? = null,
) {
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = spec.bgColors,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height),
                )
            )
            // Soft metallic light bloom
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        spec.accentColor.copy(alpha = 0.22f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.78f, size.height * 0.18f),
                    radius = size.width * 0.65f,
                ),
                radius = size.width * 0.65f,
                center = Offset(size.width * 0.78f, size.height * 0.18f),
            )
            drawPatternLayer(spec)
            if (!compactThumb) {
                val chipW = size.width * 0.142f
                val chipH = chipW * 0.76f
                val chipTop = size.height * 0.42f
                drawEmvChip(
                    gold = spec.chipGold,
                    left = size.width * 0.085f,
                    top = chipTop,
                    width = chipW,
                    height = chipH,
                )
                drawContactlessWaves(
                    color = spec.textColor.copy(alpha = 0.42f),
                    cx = size.width * 0.265f,
                    cy = chipTop + chipH * 0.5f,
                    baseR = chipH * 0.24f,
                )
            }
        }

        if (!compactThumb) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Top-left issuer crest (keeps top-right clear for balance pill)
                Column(modifier = Modifier.fillMaxWidth(0.64f)) {
                    Text(
                        text = spec.issuer,
                        color = spec.textColor,
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        letterSpacing = 1.4.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = spec.tierTag.uppercase(),
                        color = spec.accentColor.copy(alpha = 0.92f),
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 9.sp,
                        letterSpacing = 1.1.sp,
                        maxLines = 1,
                    )
                }

                // Bottom bar: card label / monogram on left, network emblem on right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = (cardLabelOverride?.takeIf { it.isNotBlank() } ?: spec.title),
                            color = spec.textColor,
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!subLabel.isNullOrBlank()) {
                            Text(
                                text = subLabel,
                                color = spec.textColor.copy(alpha = 0.68f),
                                fontFamily = FontFamily.SansSerif,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = spec.network,
                        color = spec.textColor.copy(alpha = 0.85f),
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 9.5.sp,
                        letterSpacing = 0.8.sp,
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawPatternLayer(spec: CardDesignSpec) {
    val lineColor = spec.accentColor
    when (spec.patternKind) {
        CardPatternKind.GuillocheWave -> {
            for (i in 0 until 7) {
                val p = Path()
                val baseY = size.height * (0.28f + i * 0.09f)
                p.moveTo(0f, baseY)
                var x = 0f
                while (x <= size.width) {
                    val phase = (x / size.width) * (2.6f * PI.toFloat()) + i * 0.35f
                    val y = baseY + sin(phase) * (size.height * 0.08f)
                    p.lineTo(x, y)
                    x += 12f
                }
                drawPath(p, color = lineColor.copy(alpha = 0.14f - i * 0.01f), style = Stroke(1.3f))
            }
        }
        CardPatternKind.MetalBrushed -> {
            val step = (size.height / 36f).coerceAtLeast(3f)
            var y = 0f
            var idx = 0
            while (y < size.height) {
                val alpha = if (idx % 3 == 0) 0.06f else 0.025f
                drawLine(lineColor.copy(alpha = alpha), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
                idx++
            }
            // Diagonal metal sheen band
            drawPath(
                path = Path().apply {
                    moveTo(size.width * 0.35f, 0f)
                    lineTo(size.width * 0.58f, 0f)
                    lineTo(size.width * 0.30f, size.height)
                    lineTo(size.width * 0.08f, size.height)
                    close()
                },
                color = Color.White.copy(alpha = 0.045f),
            )
        }
        CardPatternKind.MinimalTitanium -> {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = 0.25f), Color.Transparent, Color.Black.copy(alpha = 0.06f)),
                    start = Offset(0f, 0f),
                    end = Offset(size.width * 0.9f, size.height * 0.9f),
                )
            )
            drawRoundRect(
                color = spec.textColor.copy(alpha = 0.09f),
                topLeft = Offset(size.width * 0.03f, size.height * 0.045f),
                size = Size(size.width * 0.94f, size.height * 0.91f),
                cornerRadius = CornerRadius(20f, 20f),
                style = Stroke(1f),
            )
        }
        CardPatternKind.GeometricFacet -> {
            val p1 = Path().apply {
                moveTo(size.width * 0.50f, 0f)
                lineTo(size.width, size.height * 0.36f)
                lineTo(size.width * 0.72f, size.height)
                close()
            }
            val p2 = Path().apply {
                moveTo(size.width * 0.65f, size.height * 0.10f)
                lineTo(size.width, 0f)
                lineTo(size.width, size.height * 0.72f)
                close()
            }
            drawPath(p1, color = lineColor.copy(alpha = 0.10f))
            drawPath(p2, color = lineColor.copy(alpha = 0.14f))
            drawPath(p1, color = lineColor.copy(alpha = 0.22f), style = Stroke(1.2f))
        }
        CardPatternKind.AuroraSilk -> {
            for (r in 1..4) {
                drawCircle(
                    color = lineColor.copy(alpha = 0.16f - r * 0.025f),
                    radius = size.height * (0.28f + r * 0.18f),
                    center = Offset(size.width * 0.82f, size.height * 0.62f),
                    style = Stroke(1.6f),
                )
            }
        }
        CardPatternKind.EmirateGold -> {
            val cx = size.width * 0.76f
            val cy = size.height * 0.56f
            for (ring in 1..3) {
                val radius = size.height * (0.16f * ring)
                val poly = Path()
                for (v in 0..8) {
                    val angle = (v * 45.0) * PI / 180.0
                    val x = cx + cos(angle).toFloat() * radius
                    val y = cy + sin(angle).toFloat() * radius
                    if (v == 0) poly.moveTo(x, y) else poly.lineTo(x, y)
                }
                drawPath(poly, color = lineColor.copy(alpha = 0.19f), style = Stroke(1.25f))
            }
        }
        CardPatternKind.EmeraldJade -> {
            val sheen = Path().apply {
                moveTo(0f, size.height * 0.65f)
                cubicTo(
                    size.width * 0.35f, size.height * 0.25f,
                    size.width * 0.70f, size.height * 0.90f,
                    size.width, size.height * 0.30f,
                )
            }
            drawPath(sheen, color = lineColor.copy(alpha = 0.22f), style = Stroke(3.2f, cap = StrokeCap.Round))
            drawPath(sheen, color = lineColor.copy(alpha = 0.09f), style = Stroke(16f, cap = StrokeCap.Round))
        }
        CardPatternKind.CarbonMatrix -> {
            val gap = (size.width / 18f).coerceAtLeast(8f)
            var x = 0f
            while (x < size.width) {
                var y = 0f
                while (y < size.height) {
                    drawRect(
                        color = lineColor.copy(alpha = 0.07f),
                        topLeft = Offset(x, y),
                        size = Size(gap * 0.45f, gap * 0.45f),
                    )
                    y += gap
                }
                x += gap
            }
        }
    }
}

private fun DrawScope.drawEmvChip(
    gold: Boolean,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
) {
    val colors = if (gold) {
        listOf(Color(0xFFF3D98C), Color(0xFFCFA547), Color(0xFFE7C76E))
    } else {
        listOf(Color(0xFFE3E7EE), Color(0xFF9EA5B2), Color(0xFFD0D6E0))
    }
    val corner = CornerRadius(width * 0.18f, width * 0.18f)
    drawRoundRect(
        brush = Brush.linearGradient(colors, start = Offset(left, top), end = Offset(left + width, top + height)),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = corner,
    )
    val lineCol = Color.Black.copy(alpha = 0.34f)
    drawRoundRect(
        color = lineCol,
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = corner,
        style = Stroke(1.1f),
    )
    drawLine(lineCol, Offset(left, top + height * 0.36f), Offset(left + width, top + height * 0.36f), 0.9f)
    drawLine(lineCol, Offset(left, top + height * 0.64f), Offset(left + width, top + height * 0.64f), 0.9f)
    drawLine(lineCol, Offset(left + width * 0.36f, top), Offset(left + width * 0.36f, top + height), 0.9f)
    drawLine(lineCol, Offset(left + width * 0.64f, top), Offset(left + width * 0.64f, top + height), 0.9f)
}

private fun DrawScope.drawContactlessWaves(color: Color, cx: Float, cy: Float, baseR: Float) {
    for (i in 1..3) {
        val r = baseR * i
        drawArc(
            color = color,
            startAngle = -42f,
            sweepAngle = 84f,
            useCenter = false,
            topLeft = Offset(cx - r, cy - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = 1.6f, cap = StrokeCap.Round),
        )
    }
}

/** Interactive gallery picker for Ultra-HD global high-tier card skins + custom gallery import. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardDesignPickerSheet(
    selectedPreset: CardSkinPreset,
    onPickSpec: (CardDesignSpec) -> Unit,
    onImportCustomPhoto: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    var region by remember { mutableStateOf(CardRegion.All) }
    var search by remember { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val filtered = remember(region, search) {
        val q = search.trim()
        HIGH_TIER_CARD_CATALOG.filter { spec ->
            (region == CardRegion.All || spec.region == region) &&
                (q.isEmpty() ||
                    spec.title.contains(q, ignoreCase = true) ||
                    spec.issuer.contains(q, ignoreCase = true) ||
                    spec.tierTag.contains(q, ignoreCase = true) ||
                    spec.defaultCurrency.contains(q, ignoreCase = true))
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.surface,
        contentColor = c.ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("High-Tier Card Gallery", style = MikaType.Title, color = c.ink)
                    Text(
                        "${HIGH_TIER_CARD_CATALOG.size} Ultra-HD global metal & private cards",
                        style = MikaType.Caption,
                        color = c.ink3,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = c.fill,
                    border = BorderStroke(1.dp, c.hair),
                    modifier = Modifier.mikaPressClickable(clipShape = RoundedCornerShape(50)) {
                        onImportCustomPhoto()
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(MikaIcons.Photo, contentDescription = null, tint = c.accent, modifier = Modifier.size(15.dp))
                        Text("Import Photo", style = MikaType.Caption, fontWeight = FontWeight.SemiBold, color = c.ink)
                    }
                }
            }

            // Search bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.fill)
                    .border(1.dp, c.hair, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(MikaIcons.Search, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (search.isEmpty()) {
                        Text(
                            "Search BCA Solitaire, Centurion, DBS Insignia, Coutts...",
                            style = MikaType.Body,
                            color = c.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = search,
                        onValueChange = { search = it },
                        singleLine = true,
                        textStyle = MikaType.Body.copy(color = c.ink),
                        cursorBrush = SolidColor(c.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (search.isNotEmpty()) {
                    Icon(
                        MikaIcons.Close,
                        contentDescription = null,
                        tint = c.ink3,
                        modifier = Modifier.size(16.dp).clickable { search = "" },
                    )
                }
            }

            // Region filter pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CardRegion.entries.forEach { r ->
                    val active = region == r
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (active) c.accentSoft else c.fill,
                        border = BorderStroke(1.dp, if (active) c.accent else c.hair),
                        modifier = Modifier.mikaPressClickable(clipShape = RoundedCornerShape(50)) { region = r },
                    ) {
                        Text(
                            text = r.label,
                            style = MikaType.Caption,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) c.accent else c.ink2,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // 2-column Ultra-HD Card Grid
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(430.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(filtered, key = { it.preset.name }) { spec ->
                    val isSelected = spec.preset == selectedPreset
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .mikaPressClickable(clipShape = RoundedCornerShape(16.dp)) {
                                onPickSpec(spec)
                            }
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.fill.copy(alpha = 0.6f))
                            .border(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) c.accent else c.hair,
                                shape = RoundedCornerShape(16.dp),
                            )
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1.586f)
                                .clip(RoundedCornerShape(12.dp))
                                .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
                        ) {
                            HighTierCardArtCanvas(spec = spec, modifier = Modifier.fillMaxSize())
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(c.accent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(MikaIcons.Check, contentDescription = null, tint = c.onAccent, modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = spec.title,
                                style = MikaType.Caption,
                                fontWeight = FontWeight.SemiBold,
                                color = c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${spec.defaultCurrency} · ${spec.tierTag}",
                                style = MikaType.Caption,
                                fontSize = 11.sp,
                                color = c.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
