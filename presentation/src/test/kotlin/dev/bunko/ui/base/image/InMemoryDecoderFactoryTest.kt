/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.image

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertEquals

class InMemoryDecoderFactoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `only the image library's leaked copies are deleted`() {
        listOf("temp_-1101336263.tmp", "temp_9122498787.tmp", "temp_backup.tmp", "journal.tmp", "temp_1.jpg").forEach { folder.newFile(it) }
        folder.newFolder("temp_5.tmp")
        assertEquals(2, deleteLeakedImageCopies(folder.root))
        assertEquals(setOf("temp_backup.tmp", "journal.tmp", "temp_1.jpg", "temp_5.tmp"), folder.root.list()!!.toSet())
    }
}
