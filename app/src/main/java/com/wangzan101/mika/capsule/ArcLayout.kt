package com.wangzan101.mika.capsule

import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** 扇形里一个按钮的中心(像素,屏幕坐标)。 */
data class ArcSpot(val x: Int, val y: Int)

/**
 * 点开胶囊后扇形按钮摆在哪(纯函数):以胶囊中心为圆心,沿胶囊停的那条边朝屏幕里展开一段圆弧,
 * 从上到下排;停左边和停右边互为镜像。
 */
object ArcLayout {
    /** 按钮直径(dp)。 */
    const val BUTTON_DP = 46

    /** 圆弧半径(dp):比旧版更紧凑。 */
    fun radiusDp(n: Int): Int = when {
        n >= 7 -> 148
        n == 6 -> 128
        else -> 96
    }

    /** 圆弧跨的角度(度)。 */
    fun spanDeg(n: Int): Int = when {
        n >= 7 -> 156
        n == 6 -> 148
        else -> 136
    }

    const val VERTICAL_STEP_DP = 54
    const val VERTICAL_OFFSET_DP = 0

    /**
     * [n] 个按钮的中心,从上到下。支持紧凑圆弧([CapsuleMenuStyle.Arc])与直列下拉([CapsuleMenuStyle.Vertical])。
     */
    fun spots(
        n: Int,
        side: DockSide,
        cx: Int,
        cy: Int,
        top: Int,
        bottom: Int,
        density: Float,
        style: CapsuleMenuStyle = CapsuleMenuStyle.Arc,
    ): List<ArcSpot> {
        if (n <= 0) return emptyList()
        val half = ceil(BUTTON_DP * density / 2).toInt()
        val dir = if (side == DockSide.Right) -1 else 1
        if (style == CapsuleMenuStyle.Vertical) {
            val room = (bottom - top - 2 * half).coerceAtLeast(1)
            val nominalStep = VERTICAL_STEP_DP * density.toDouble()
            val minStep = BUTTON_DP * density.toDouble()
            val step = if (n > 1 && nominalStep * (n - 1) > room) {
                maxOf(room.toDouble() / (n - 1), minStep)
            } else nominalStep
            val x = cx + dir * (VERTICAL_OFFSET_DP * density).roundToInt()
            val raw = List(n) { i ->
                ArcSpot(x, cy + (i * step).roundToInt())
            }
            val upper = raw.first().y - half
            val lower = raw.last().y + half
            var shift = minOf(0, bottom - lower)
            if (upper + shift < top) shift = top - upper
            return raw.map { it.copy(y = it.y + shift) }
        }
        val span = spanDeg(n).toDouble()
        val r = fitRadius(n, span, radiusDp(n) * density.toDouble(), BUTTON_DP * density.toDouble(), bottom - top - 2 * half)
        // Subtract cos(span/2) * r so the outermost arc buttons sit flush against cx at the screen edge.
        val edgeCos = if (n == 1) 1.0 else cos(Math.toRadians(span / 2.0))
        // 先把偏移量取整再加减,左右两边才严格镜像
        val raw = List(n) { i ->
            val theta = Math.toRadians(if (n == 1) 0.0 else -span / 2 + i * span / (n - 1))
            val inset = ((cos(theta) - edgeCos) * r).roundToInt()
            ArcSpot(cx + dir * inset, cy + (sin(theta) * r).roundToInt())
        }
        val upper = raw.first().y - half
        val lower = raw.last().y + half
        // 先往上挪到下沿不出 bottom,再往下挪到上沿不出 top,后一步赢
        var shift = minOf(0, bottom - lower)
        if (upper + shift < top) shift = top - upper
        return raw.map { it.copy(y = it.y + shift) }
    }

    /**
     * 实际用的半径(像素):按钮中心上下能占 [room] 高,放得下就用原半径 [nominal];放不下就缩到刚好放下,
     * 但不小于相邻两个按钮中心正好隔一个按钮直径 [button] 的那个半径。取整会差 1px 左右,两头各留 1px。
     */
    private fun fitRadius(n: Int, span: Double, nominal: Double, button: Double, room: Int): Double {
        if (n < 2) return nominal
        val reach = sin(Math.toRadians(span / 2))
        if (2 * reach * nominal <= room) return nominal
        val floor = button / (2 * sin(Math.toRadians(span / (n - 1) / 2))) + 1
        return maxOf((room - 1) / (2 * reach), floor).coerceAtMost(nominal)
    }
}
