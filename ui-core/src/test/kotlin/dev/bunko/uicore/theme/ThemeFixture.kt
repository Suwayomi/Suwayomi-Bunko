/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.uicore.theme

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object ThemeFixture {
    class Tint(
        val accent: Int,
        val surfaces: List<Int>,
    )

    class Variant(
        val id: String,
        val palette: List<Int>,
        val tokens: List<Pair<String, Int>>,
        val tinted: List<Tint>,
    )

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    val variants: List<Variant> =
        Json
            .parseToJsonElement(checkNotNull(ThemeFixture::class.java.getResource("/theme-tokens.json")).readText())
            .jsonObject
            .getValue("variants")
            .jsonArray
            .map { item ->
                val o = item.jsonObject
                Variant(
                    id = o.text("id"),
                    palette = o.getValue("palette").jsonArray.map { Fixture.parseRgb(it.jsonPrimitive.content) },
                    tokens =
                        o.getValue("tokens").jsonArray.map {
                            it.jsonObject.text("name") to Fixture.parseRgb(it.jsonObject.text("hex"))
                        },
                    tinted =
                        o.getValue("tinted").jsonArray.map { tint ->
                            Tint(
                                Fixture.parseRgb(tint.jsonObject.text("accent")),
                                tint.jsonObject.getValue("surfaces").jsonArray.map { Fixture.parseRgb(it.jsonPrimitive.content) },
                            )
                        },
                )
            }

    fun palette(variant: Variant): Palette = variant.palette.let { (bg, surface, accent, text) -> Palette.of(bg, surface, accent, text) }
}
