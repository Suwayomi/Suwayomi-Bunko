/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.prefs

import dev.bunko.core.prefs.Preference
import dev.bunko.core.prefs.PreferenceStoreFactory
import dev.bunko.domain.chapter.model.ChapterListOptions
import dev.bunko.domain.chapter.model.ChapterSort
import dev.bunko.domain.library.model.Sort
import dev.bunko.domain.server.service.ServerPreferences
import dev.bunko.domain.ui.model.StartScreen
import io.ktor.http.Url
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.plus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import android.os.Looper
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class PreferenceStoreTest {
    private lateinit var factory: PreferenceStoreFactory

    @Before
    fun setUp() {
        factory = PreferenceStoreFactory(RuntimeEnvironment.getApplication())
    }

    private fun <T> roundTrip(
        preference: Preference<T>,
        value: T,
    ) {
        assertFalse(preference.isSet())
        assertEquals(preference.defaultValue(), preference.get())
        preference.set(value)
        assertTrue(preference.isSet())
        assertEquals(value, preference.get())
        preference.delete()
        assertFalse(preference.isSet())
        assertEquals(preference.defaultValue(), preference.get())
    }

    @Test
    fun `every adapter round-trips`() {
        val store = factory.create("test")
        roundTrip(store.getString("string", "a"), "b")
        roundTrip(store.getLong("long", 1), Long.MAX_VALUE)
        roundTrip(store.getInt("int", 1), -7)
        roundTrip(store.getFloat("float", 1f), 0.25f)
        roundTrip(store.getBoolean("boolean", false), true)
        roundTrip(store.getStringSet("set", setOf("x")), setOf("y", "z"))
        roundTrip(store.getJsonObject("list", listOf(1L), ListSerializer(Long.serializer())), listOf(2L, 3L))
        roundTrip(
            store.getJsonObject("options", ChapterListOptions(), ChapterListOptions.serializer()),
            ChapterListOptions(sort = ChapterSort.NUMBER, excludedScanlators = setOf("a b")),
        )
        roundTrip(store.getEnum("sort", Sort.ALPHABETICAL, Sort.serializer()), Sort.TOTAL_CHAPTERS)
        roundTrip(store.getEnum("start", StartScreen.Library, StartScreen.serializer()), StartScreen.History)
    }

    @Test
    fun `enums are stored by serial name`() {
        val store = factory.create("test")
        store.getEnum("start", StartScreen.Library, StartScreen.serializer()).set(StartScreen.History)
        assertEquals("Updates", factory.settings("test").getString("start", ""))
    }

    @Test
    fun `an unreadable value reads as the default`() {
        val raw = factory.settings("test")
        val store = factory.create("test")
        raw.putString("sort", "NO_SUCH_SORT")
        assertEquals(Sort.UNREAD, store.getEnum("sort", Sort.UNREAD, Sort.serializer()).get())
        raw.putInt("old", 3)
        assertEquals(Sort.UNREAD, store.getEnum("old", Sort.UNREAD, Sort.serializer()).get())
        raw.putString("json", "{not json")
        assertEquals(listOf(9L), store.getJsonObject("json", listOf(9L), ListSerializer(Long.serializer())).get())
    }

    @Test
    fun `isSet matches the key exactly`() {
        val server = ServerPreferences(factory.create("server"))
        server.proxyHttpHost().set("proxy.lan")
        assertFalse(server.proxy().isSet())
        assertFalse(factory.create("server").getStringSet("proxy").isSet())
    }

    private fun <T> collect(
        flow: Flow<T>,
        block: suspend () -> Unit,
    ): List<T> =
        runBlocking {
            val seen = mutableListOf<T>()
            val job = launch(start = CoroutineStart.UNDISPATCHED) { flow.collect { seen += it } }
            block()
            repeat(3) { yield() }
            job.cancel()
            seen
        }

    private suspend fun settle() {
        shadowOf(Looper.getMainLooper()).idle()
        repeat(3) { yield() }
    }

    @Test
    fun `a write wakes only its own store and key`() {
        val update = factory.create("update").getBoolean("enabled")
        val discord = factory.create("discord").getBoolean("enabled")
        val other = factory.create("update").getBoolean("other")
        val seen = collect(update.changes()) {
            discord.set(true)
            other.set(true)
            settle()
            update.set(true)
            settle()
        }
        assertEquals(listOf(true), seen)
    }

    @Test
    fun `writes made elsewhere are seen, equal values are not`() {
        val preference = factory.create("test").getInt("n")
        val seen = collect(preference.changes()) {
            factory.settings("test").putInt("n", 1)
            settle()
            factory.create("test").getInt("n").set(1)
            settle()
            preference.set(2)
            settle()
        }
        assertEquals(listOf(1, 2), seen)
    }

    @Test
    fun `a collected preference hears changes after its store is let go`() {
        val context = RuntimeEnvironment.getApplication()
        val changes = PreferenceStoreFactory(context).create("test").getInt("n").changes()
        val seen = collect(changes) {
            repeat(3) {
                System.gc()
                System.runFinalization()
                Thread.sleep(50)
            }
            factory.settings("test").putInt("n", 1)
            settle()
        }
        assertEquals(listOf(1), seen)
    }

    @Test
    fun `a state keeps a write made before its collector starts`() {
        val preference = factory.create("test").getInt("n")
        val state = runBlocking {
            val scope = this + Job()
            val state = preference.stateIn(scope)
            preference.set(1)
            settle()
            scope.cancel()
            state
        }
        assertEquals(1, state.value)
    }

    @Test
    fun `a flattened key wakes its root`() {
        val set = factory.create("test").getStringSet("langs")
        val seen = collect(set.changes()) {
            set.set(setOf("en"))
            settle()
        }
        assertEquals(listOf(setOf("en")), seen)
    }

    @Test
    fun `changing the server address is one change`() {
        val server = ServerPreferences(factory.create("server"))
        val seen = collect(server.serverUrl().changes()) {
            settle()
            server.serverUrl().set(Url("https://example.org:8443/prefix"))
            settle()
            server.serverUrl().set(Url("https://example.org:8443/prefix"))
            settle()
            server.serverUrl().set(Url("https://example.org:9000/prefix"))
            settle()
        }
        assertEquals(listOf(Url("https://example.org:8443/prefix"), Url("https://example.org:9000/prefix")), seen)
    }
}
