/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.manga.interactor

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FindMigrationMatchTest {
    private val root: JsonObject =
        Json
            .parseToJsonElement(
                checkNotNull(FindMigrationMatchTest::class.java.getResource("/migration-match.json")).readText(),
            ).jsonObject

    private val cases = root.getValue("cases").jsonArray.map { it.jsonObject }

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    private fun JsonObject.weight(key: String) = getValue(key).jsonPrimitive.float

    private fun JsonObject.key(key: String) =
        getValue(key).jsonObject.let {
            FindMigrationMatch.TitleKey(it.text("literal"), it.text("full"), it.text("main"))
        }

    @Test
    fun theConstantsAreTheDesktops() {
        assertEquals(root.weight("threshold"), FindMigrationMatch.THRESHOLD)
        assertEquals(root.weight("bracket_weight"), FindMigrationMatch.BRACKET_WEIGHT)
        assertEquals(root.weight("subtitle_weight"), FindMigrationMatch.SUBTITLE_WEIGHT)
    }

    @Test
    fun everyFixtureCaseMatchesTheDesktop() {
        assertTrue(cases.size >= 35)
        cases.forEach { case ->
            val name = case.text("name")
            val a = FindMigrationMatch.titleKey(case.text("a"))
            val b = FindMigrationMatch.titleKey(case.text("b"))
            assertEquals(case.key("a_key"), a, name)
            assertEquals(case.key("b_key"), b, name)
            val score = FindMigrationMatch.score(a, b)
            val expected = case.weight("score")
            assertTrue(abs(score - expected) <= 1e-6f, "$name: $score, expected $expected")
            assertEquals(case.getValue("matches").jsonPrimitive.boolean, score >= FindMigrationMatch.THRESHOLD, name)
        }
    }

    @Test
    fun everySearchQueryMatchesTheDesktop() {
        val queries = root.getValue("queries").jsonArray.map { it.jsonObject }
        assertTrue(queries.size >= 9)
        queries.forEach { q ->
            assertEquals(
                q.getValue("queries").jsonArray.map { it.jsonPrimitive.content },
                FindMigrationMatch.searchQueries(q.text("title"), q.text("keywords")),
                q.text("title"),
            )
        }
    }

    @Test
    fun countsCodePointsNotUtf16Units() {
        assertEquals(1f - 1f / 3, FindMigrationMatch.similarity("\uD842\uDFB7野家", "吉野家"))
        assertEquals("ガンダム", FindMigrationMatch.key("\u30AB\u3099ンタ\u3099ム"))
    }
}
