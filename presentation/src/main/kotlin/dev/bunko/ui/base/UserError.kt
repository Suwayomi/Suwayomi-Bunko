/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.ui.base

import dev.bunko.domain.server.ConnectionError
import dev.bunko.domain.server.toConnectionError
import dev.bunko.domain.track.interactor.TrackerSessionExpired
import dev.bunko.i18n.MR
import dev.bunko.uicore.vm.ViewModel
import dev.icerock.moko.resources.StringResource

val ConnectionError.userMessage: StringResource
    get() = if (this is ConnectionError.Other) MR.strings.error_generic else message

val ConnectionError.message: StringResource
    get() = when (this) {
        is ConnectionError.Unauthorized -> MR.strings.conn_error_unauthorized
        is ConnectionError.HostNotFound -> MR.strings.conn_error_host_not_found
        is ConnectionError.Unreachable -> MR.strings.conn_error_unreachable
        is ConnectionError.Timeout -> MR.strings.conn_error_timeout
        is ConnectionError.Tls -> MR.strings.conn_error_tls
        is ConnectionError.NotSuwayomi -> MR.strings.conn_error_not_suwayomi
        is ConnectionError.Other -> MR.strings.conn_error_other
    }

val Throwable.userMessage: StringResource
    get() = if (this is TrackerSessionExpired) MR.strings.tracker_session_rejected else toConnectionError().userMessage

fun ViewModel.toastFailure(failure: Throwable) = toast(failure.userMessage.toPlatformString())

fun ViewModel.toastFailure(
    failure: Throwable,
    template: StringResource,
) = toast(template.toPlatformString(failure.userMessage.toPlatformString()))
