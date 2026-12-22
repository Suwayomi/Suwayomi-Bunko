/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.server

sealed class ServerException(
    message: String,
) : Exception(message)

class ServerRejectedException(
    message: String,
) : ServerException(message)

class ServerUnauthorizedException(
    message: String,
) : ServerException(message)

class ServerAnswerException(
    message: String,
) : ServerException(message)
