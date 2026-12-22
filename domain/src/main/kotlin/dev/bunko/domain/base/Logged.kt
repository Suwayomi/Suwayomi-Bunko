/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.base

import com.diamondedge.logging.KmLog
import kotlinx.coroutines.CancellationException

inline fun <T> KmLog.logged(
    message: () -> String,
    block: () -> T,
): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        warn(e) { message() }
        Result.failure(e)
    }
