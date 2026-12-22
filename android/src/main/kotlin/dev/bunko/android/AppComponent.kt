/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.android

import android.annotation.SuppressLint
import android.content.Context
import dev.bunko.core.di.AppScope
import dev.bunko.data.DataComponent
import dev.bunko.domain.DomainComponent
import dev.bunko.ui.ViewModelComponent
import dev.bunko.ui.base.UiComponent
import dev.bunko.ui.reader.ReaderIntents
import me.tatarka.inject.annotations.Component
import me.tatarka.inject.annotations.Provides

@AppScope
@Component
abstract class AppComponent(
    @get:AppScope
    @get:Provides
    val context: Context,
) : ViewModelComponent,
    DataComponent,
    DomainComponent,
    UiComponent {
    val bind: ViewModelComponent
        @Provides get() = this

    @Provides
    fun readerActivityIntents(): ReaderIntents = ReaderActivity.Intents

    companion object {
        @SuppressLint("StaticFieldLeak")
        private var appComponentInstance: AppComponent? = null

        fun getInstance(context: Context) =
            appComponentInstance ?: create(context)
                .also { appComponentInstance = it }
    }
}
