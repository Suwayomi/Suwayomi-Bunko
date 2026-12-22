/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import dev.bunko.uicore.components.ErrorScreen
import dev.bunko.uicore.components.LoadStateCrossfade
import dev.bunko.uicore.resources.stringResource
import dev.icerock.moko.resources.StringResource

@Immutable
sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>

    data class Failed(
        val reason: StringResource,
    ) : LoadState<Nothing>

    data class Loaded<out T>(
        val value: T,
    ) : LoadState<T>

    companion object {
        fun failed(error: Throwable): Failed = Failed(error.userMessage)
    }
}

val <T> LoadState<T>.loaded: T?
    get() = (this as? LoadState.Loaded)?.value

inline fun <T, R> LoadState<T>.map(transform: (T) -> R): LoadState<R> =
    when (this) {
        LoadState.Loading -> LoadState.Loading
        is LoadState.Failed -> this
        is LoadState.Loaded -> LoadState.Loaded(transform(value))
    }

fun <T> Result<T>.toLoadState(): LoadState<T> = fold({ LoadState.Loaded(it) }, { LoadState.failed(it) })

@Composable
fun <T> LoadStateContent(
    state: LoadState<T>,
    skeleton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    retry: (() -> Unit)? = null,
    content: @Composable (T) -> Unit,
) {
    LoadStateCrossfade(state, modifier) { current ->
        when (current) {
            LoadState.Loading -> skeleton()
            is LoadState.Failed -> ErrorScreen(stringResource(current.reason), retry = retry)
            is LoadState.Loaded -> content(current.value)
        }
    }
}
