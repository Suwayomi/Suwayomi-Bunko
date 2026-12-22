/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base.state

import androidx.lifecycle.ViewModelProvider.NewInstanceFactory.Companion.VIEW_MODEL_KEY
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.screen.Screen

inline fun <reified T : ScreenModel> CreationExtras.addScreenModelKey(
    screen: Screen,
    tag: String?,
): CreationExtras =
    MutableCreationExtras(this).apply {
        set(
            VIEW_MODEL_KEY,
            "${screen.key}:${T::class.qualifiedName}:${tag ?: "default"}",
        )
    }
