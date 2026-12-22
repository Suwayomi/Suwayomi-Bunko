/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.theme

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object Fixture {
    class Cover(
        val name: String,
        val colors: List<Pair<String, Int>>,
    )

    class Scheme(
        val theme: String,
        val primary: Int,
        val onPrimary: Int,
        val primaryContainer: Int,
        val onPrimaryContainer: Int,
    )

    class Expected(
        val cover: String,
        val dominant: Int?,
        val schemes: List<Scheme>,
    )

    private val root: JsonObject =
        Json
            .parseToJsonElement(
                checkNotNull(Fixture::class.java.getResource("/cover-accent.json")).readText(),
            ).jsonObject

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    private fun JsonObject.color(key: String) = parseRgb(text(key))

    fun parseRgb(hex: String): Int = hex.removePrefix("#").take(6).toInt(16)

    val sampleSize: Int = root.getValue("sample_size").jsonPrimitive.int

    val covers: List<Cover> =
        root.getValue("covers").jsonArray.map { cover ->
            val o = cover.jsonObject
            Cover(
                o.text("name"),
                o.getValue("colors").jsonArray.map {
                    val pair = it.jsonArray
                    pair[0].jsonPrimitive.content to pair[1].jsonPrimitive.int
                },
            )
        }

    val backgrounds: Map<String, Int> =
        root.getValue("backgrounds").jsonArray.associate { it.jsonObject.text("theme") to it.jsonObject.color("bg") }

    val expected: List<Expected> =
        root.getValue("expected").jsonArray.map { item ->
            val o = item.jsonObject
            Expected(
                o.text("cover"),
                o["dominant"]?.jsonPrimitive?.takeIf { it.isString }?.content?.let(::parseRgb),
                o.getValue("schemes").jsonArray.map {
                    val s = it.jsonObject
                    Scheme(
                        s.text("theme"),
                        s.color("primary"),
                        s.color("on_primary"),
                        s.color("primary_container"),
                        s.color("on_primary_container"),
                    )
                },
            )
        }

    fun pixels(cover: Cover): IntArray {
        val n = sampleSize * sampleSize
        val total = cover.colors.sumOf { it.second }
        val counts = cover.colors.map { n * it.second / maxOf(total, 1) }
        val out = IntArray(n)
        var at = 0
        cover.colors.forEachIndexed { i, (hex, _) ->
            val body = hex.removePrefix("#")
            val alpha = if (body.length >= 8) body.substring(6, 8).toInt(16) else 0xFF
            val argb = (alpha shl 24) or body.take(6).toInt(16)
            val count = counts[i] + if (i == 0) n - counts.sum() else 0
            repeat(count) { out[at++] = argb }
        }
        return out
    }
}
