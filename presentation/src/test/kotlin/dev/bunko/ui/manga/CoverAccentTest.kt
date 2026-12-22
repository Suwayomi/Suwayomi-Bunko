/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.manga

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoverAccentTest {
    private val fixture: JsonObject =
        Json
            .parseToJsonElement(checkNotNull(javaClass.getResource("/cover-accent.json")).readText())
            .jsonObject

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    private fun hex(color: Color) = "#%06x".format(color.toArgb() and 0xFFFFFF)

    private fun color(hex: String) = Color(0xFF000000.toInt() or hex.removePrefix("#").take(6).toInt(16))

    private fun pixels(cover: JsonObject): IntArray {
        val n = fixture.getValue("sample_size").jsonPrimitive.int.let { it * it }
        val colors =
            cover.getValue("colors").jsonArray.map {
                it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.int
            }
        val total = colors.sumOf { it.second }
        val counts = colors.map { n * it.second / maxOf(total, 1) }
        val out = IntArray(n)
        var at = 0
        colors.forEachIndexed { i, (hex, _) ->
            val body = hex.removePrefix("#")
            val alpha = if (body.length >= 8) body.substring(6, 8).toInt(16) else 0xFF
            val argb = (alpha shl 24) or body.take(6).toInt(16)
            repeat(counts[i] + if (i == 0) n - counts.sum() else 0) { out[at++] = argb }
        }
        return out
    }

    @Test
    fun theSharedFixtureMatches() {
        val covers = fixture.getValue("covers").jsonArray.associate { it.jsonObject.text("name") to it.jsonObject }
        val backgrounds =
            fixture.getValue("backgrounds").jsonArray.associate {
                it.jsonObject.text("theme") to color(it.jsonObject.text("bg"))
            }
        var schemes = 0
        for (item in fixture.getValue("expected").jsonArray) {
            val expected = item.jsonObject
            val name = expected.text("cover")
            val dominant = dominantColor(pixels(covers.getValue(name)))
            val want = expected.getValue("dominant").jsonPrimitive.takeIf { it.isString }?.content
            assertEquals(want, dominant?.let(::hex), name)
            for (s in expected.getValue("schemes").jsonArray.map { it.jsonObject }) {
                val bg = backgrounds.getValue(s.text("theme"))
                val got = lightColorScheme().withAccent(contrastSafeAccent(dominant!!, bg), bg)
                val where = "$name on ${s.text("theme")}"
                assertEquals(s.text("primary"), hex(got.primary), where)
                assertEquals(s.text("on_primary"), hex(got.onPrimary), where)
                assertEquals(s.text("primary_container"), hex(got.primaryContainer), where)
                assertEquals(s.text("on_primary_container"), hex(got.onPrimaryContainer), where)
                schemes++
            }
        }
        assertEquals(8 * backgrounds.size, schemes)
    }
}
