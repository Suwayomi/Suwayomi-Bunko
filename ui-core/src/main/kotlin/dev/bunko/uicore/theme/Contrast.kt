/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.theme

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.truncate

object Contrast {
    data class Lab(
        val l: Double,
        val a: Double,
        val b: Double,
    )

    const val AA = 4.5

    const val AAA = 7.0

    const val NON_TEXT = 3.0

    private const val WHITE = 0xFFFFFF
    private const val BLACK = 0x000000

    const val STEPS = 24

    private const val GAMUT_TOLERANCE = 1.0 / (1 shl 23)

    private val LINEAR_TO_LMS =
        arrayOf(
            doubleArrayOf(0.4122214708, 0.5363325363, 0.0514459929),
            doubleArrayOf(0.2119034982, 0.6806995451, 0.1073969566),
            doubleArrayOf(0.0883024619, 0.2817188376, 0.6299787005),
        )
    private val LMS_TO_LAB =
        arrayOf(
            doubleArrayOf(0.2104542553, 0.793617785, -0.0040720468),
            doubleArrayOf(1.9779984951, -2.428592205, 0.4505937099),
            doubleArrayOf(0.0259040371, 0.7827717662, -0.808675766),
        )
    private val LAB_TO_LMS =
        arrayOf(
            doubleArrayOf(1.0, 0.3963377774, 0.2158037573),
            doubleArrayOf(1.0, -0.1055613458, -0.0638541728),
            doubleArrayOf(1.0, -0.0894841775, -1.291485548),
        )
    private val LMS_TO_LINEAR =
        arrayOf(
            doubleArrayOf(4.0767416621, -3.3077115913, 0.2309699292),
            doubleArrayOf(-1.2684380046, 2.6097574011, -0.3413193965),
            doubleArrayOf(-0.0041960863, -0.7034186147, 1.707614701),
        )
    private val LUMINANCE = doubleArrayOf(0.2126, 0.7152, 0.0722)

    private val LN21 = ln(21.0)
    private val PATH_SCALE = 2.0 / LN21
    private val PATH_TRANSLATE = -ln(0.05 * 1.05) / LN21

    private fun apply(
        m: Array<DoubleArray>,
        v: DoubleArray,
    ): DoubleArray = DoubleArray(3) { m[it][0] * v[0] + m[it][1] * v[1] + m[it][2] * v[2] }

    private fun roundHalfAway(v: Double): Double {
        val t = truncate(v)
        return if (abs(v - t) >= 0.5) t + sign(v) else t
    }

    fun decode(v: Double): Double = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)

    fun encode(v: Double): Double = if (v <= 0.0031308) v * 12.92 else 1.055 * v.pow(1.0 / 2.4) - 0.055

    private fun linear(lab: Lab): DoubleArray {
        val lms = apply(LAB_TO_LMS, doubleArrayOf(lab.l, lab.a, lab.b))
        return apply(LMS_TO_LINEAR, DoubleArray(3) { lms[it] * lms[it] * lms[it] })
    }

    fun fromLinear(rgb: DoubleArray): Lab {
        val lms = apply(LINEAR_TO_LMS, rgb)
        val lab = apply(LMS_TO_LAB, DoubleArray(3) { cbrt(lms[it]) })
        return Lab(lab[0], lab[1], lab[2])
    }

    fun toLab(rgb: Int): Lab =
        fromLinear(
            doubleArrayOf(
                decode(((rgb shr 16) and 0xFF) / 255.0),
                decode(((rgb shr 8) and 0xFF) / 255.0),
                decode((rgb and 0xFF) / 255.0),
            ),
        )

    fun inGamut(lab: Lab): Boolean = linear(lab).all { it >= -GAMUT_TOLERANCE && it <= 1.0 + GAMUT_TOLERANCE }

    private fun scaleChroma(
        lab: Lab,
        k: Double,
    ): Lab = Lab(lab.l, lab.a * k, lab.b * k)

    fun quantized(v: Double): Double {
        val q = (1 shl STEPS).toDouble()
        return roundHalfAway(v * q) / q
    }

    fun least(holds: (Double) -> Boolean): Double {
        if (holds(0.0)) return 0.0
        var lo = 0.0
        var hi = 1.0
        repeat(STEPS) {
            val mid = (lo + hi) / 2.0
            if (holds(mid)) hi = mid else lo = mid
        }
        return hi
    }

    fun toRgb(lab: Lab): Int {
        val clamped = Lab(lab.l.coerceIn(0.0, 1.0), lab.a, lab.b)
        val k = 1.0 - least { t -> inGamut(scaleChroma(clamped, 1.0 - t)) }
        val (r, g, b) =
            linear(scaleChroma(clamped, k)).map { roundHalfAway(255.0 * encode(it.coerceIn(0.0, 1.0))).toInt() }
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun rendered(lab: Lab): Lab = toLab(toRgb(lab))

    fun chroma(lab: Lab): Double = hypot(lab.a, lab.b)

    fun lch(
        l: Double,
        c: Double,
        hueDegrees: Double,
    ): Lab {
        val h = Math.toRadians(hueDegrees)
        return Lab(l, c * cos(h), c * sin(h))
    }

    fun mix(
        a: Lab,
        b: Lab,
        t: Double,
    ): Lab = Lab(a.l + (b.l - a.l) * t, a.a + (b.a - a.a) * t, a.b + (b.b - a.b) * t)

    fun hue(lab: Lab): Double {
        val degrees = Math.toDegrees(atan2(lab.b, lab.a)) % 360.0
        return if (degrees < 0.0) degrees + 360.0 else degrees
    }

    private fun luminance(lab: Lab): Double {
        val rgb = linear(lab)
        return (LUMINANCE[0] * rgb[0] + LUMINANCE[1] * rgb[1] + LUMINANCE[2] * rgb[2]).coerceAtLeast(0.0)
    }

    fun axis(lab: Lab): Double = PATH_SCALE * ln(luminance(lab) + 0.05) + PATH_TRANSLATE

    fun span(ratio: Double): Double = PATH_SCALE * ln(ratio)

    fun contrast(
        a: Lab,
        b: Lab,
    ): Double = 21.0.pow(abs(axis(a) - axis(b)) / 2.0)

    fun side(lab: Lab): Double = if (axis(lab) < 0.0) -1.0 else 1.0

    private fun pole(side: Double): Lab = if (side < 0.0) Lab(0.0, 0.0, 0.0) else Lab(1.0, 0.0, 0.0)

    fun luminanceOf(rgb: Int): Double {
        val channel = { shift: Int -> decode(((rgb shr shift) and 0xFF) / 255.0) }
        return (LUMINANCE[0] * channel(16) + LUMINANCE[1] * channel(8) + LUMINANCE[2] * channel(0)).coerceAtLeast(0.0)
    }

    fun ratio(
        a: Int,
        b: Int,
    ): Double {
        val (la, lb) = luminanceOf(a) to luminanceOf(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    fun readable(fill: Int): Int = (0xFF shl 24) or if (ratio(WHITE, fill) >= ratio(BLACK, fill)) WHITE else BLACK

    fun place(
        seed: Lab,
        x: Double,
    ): Lab {
        val y = quantized((exp((x - PATH_TRANSLATE) / PATH_SCALE) - 0.05).coerceIn(0.0, 1.0))
        val at = { k: Double ->
            val scaled = scaleChroma(seed, k)
            Lab(least { l -> luminance(Lab(l, scaled.a, scaled.b)) >= y }, scaled.a, scaled.b)
        }
        return at(1.0 - least { t -> inGamut(at(1.0 - t)) })
    }

    private fun readsOn(
        grounds: List<Lab>,
        ratio: Double,
    ): (Lab) -> Boolean {
        val xs = grounds.map { axis(rendered(it)) }
        val need = span(ratio)
        return { lab ->
            val x = axis(rendered(lab))
            xs.all { abs(x - it) >= need }
        }
    }

    fun settle(
        seed: Lab,
        grounds: List<Lab>,
        ratio: Double,
        towardPole: Double,
    ): Lab {
        val x0 = axis(seed)
        val reads = readsOn(grounds, ratio)
        val at = { t: Double -> place(seed, x0 + (towardPole - x0) * t) }
        return at(least { t -> reads(at(t)) })
    }

    fun legible(
        seed: Lab,
        grounds: List<Lab>,
        ratio: Double,
    ): Lab {
        if (readsOn(grounds, ratio)(seed)) return seed
        val xs = grounds.map { axis(it) }
        val lo = xs.fold(Double.POSITIVE_INFINITY, ::minOf)
        val hi = xs.fold(Double.NEGATIVE_INFINITY, ::maxOf)
        val x0 = axis(seed)
        val d = span(ratio)
        val below = lo - d
        val above = hi + d
        val roomBelow = below >= -1.0
        val roomAbove = above <= 1.0
        val towardPole =
            when {
                roomBelow && roomAbove -> if (x0 - below <= above - x0) -1.0 else 1.0
                roomBelow -> -1.0
                roomAbove -> 1.0
                else -> if (lo + 1.0 >= 1.0 - hi) -1.0 else 1.0
            }
        return settle(seed, grounds, ratio, towardPole)
    }

    fun along(
        from: Lab,
        to: Lab,
        grounds: List<Lab>,
        ratio: Double,
    ): Lab {
        val reads = readsOn(grounds, ratio)
        return mix(from, to, least { t -> reads(mix(from, to, t)) })
    }

    fun toward(
        from: Lab,
        to: Lab,
        x: Double,
    ): Lab {
        val rising = axis(to) >= axis(from)
        return mix(from, to, least { t -> (axis(mix(from, to, t)) >= x) == rising })
    }

    fun ink(
        fill: Lab,
        tints: List<Lab>,
    ): Lab {
        val across = -side(fill)
        val tint = tints.firstOrNull { side(it) == across } ?: pole(across)
        return legible(tint, listOf(fill), AA)
    }

    enum class Primary(
        private val rgb: Int,
    ) {
        Red(0xFF0000),
        Yellow(0xFFFF00),
        Green(0x00FF00),
        ;

        fun lab(): Lab = toLab(rgb)
    }
}
