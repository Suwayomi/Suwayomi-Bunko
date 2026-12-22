/*
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.bunko.domain.backup.model

data class MissingSource(
    val id: Long,
    val name: String,
)

data class BackupValidationResult(
    val missingSources: List<MissingSource>,
)
